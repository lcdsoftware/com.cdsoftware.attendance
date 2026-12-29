package com.cdsoftware.lirion.attendance.process;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;

import org.json.JSONObject;

/** Configuration for the remote attendance integration, with no embedded environment values. */
final class AttendanceRestConfig {
    private final String baseUrl;
    private final String userName;
    private final String password;
    private final int remoteClientId;
    private final int remoteRoleId;
    private final int remoteOrgId;
    private final int remoteWarehouseId;
    private final String language;
    final String deviceSerial;

    private AttendanceRestConfig(String baseUrl, String userName, String password, int remoteClientId,
            int remoteRoleId, int remoteOrgId, int remoteWarehouseId, String language, String deviceSerial) {
        this.baseUrl = baseUrl;
        this.userName = userName;
        this.password = password;
        this.remoteClientId = remoteClientId;
        this.remoteRoleId = remoteRoleId;
        this.remoteOrgId = remoteOrgId;
        this.remoteWarehouseId = remoteWarehouseId;
        this.language = language;
        this.deviceSerial = deviceSerial;
    }

    static AttendanceRestConfig load(int localClientId, Function<String, String> config,
            Function<String, String> environment) {
        if (localClientId <= 0) throw invalid("cliente local");
        String base = httpsBase(required(config, "CDS_AT_BASE_URL"));
        String username = required(config, "CDS_AT_REST_USERNAME");
        if ("SuperUser".equalsIgnoreCase(username)) throw invalid("CDS_AT_REST_USERNAME");
        String passwordEnv = required(config, "CDS_AT_REST_PASSWORD_ENV");
        // Prevent a tenant's configuration from reading unrelated process variables or another tenant's secret.
        if (!passwordEnv.matches("CDS_AT_REST_SECRET_" + localClientId + "(?:_[A-Z0-9_]+)?"))
            throw invalid("CDS_AT_REST_PASSWORD_ENV");
        String password = environment.apply(passwordEnv);
        if (password == null || password.isBlank()) throw invalid("credencial protegida de Attendance");
        int client = integer(config, "CDS_AT_REST_CLIENT_ID", 1);
        int role = integer(config, "CDS_AT_REST_ROLE_ID", 1);
        int org = integer(config, "CDS_AT_REST_ORG_ID", 0);
        int warehouse = integer(config, "CDS_AT_REST_WAREHOUSE_ID", 0);
        String language = required(config, "CDS_AT_REST_LANGUAGE");
        String device = config.apply("CDS_AT_REST_DEVICE_SN");
        return new AttendanceRestConfig(base, username, password, client, role, org, warehouse,
                language, device);
    }

    private static String required(Function<String, String> config, String key) {
        String value = config.apply(key);
        if (value == null || value.isBlank()) throw invalid(key);
        return value.trim();
    }

    private static int integer(Function<String, String> config, String key, int minimum) {
        try {
            int value = Integer.parseInt(required(config, key));
            if (value < minimum) throw invalid(key);
            return value;
        } catch (NumberFormatException e) {
            throw invalid(key);
        }
    }

    private static String httpsBase(String configured) {
        try {
            URI uri = URI.create(configured);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null)
                throw invalid("CDS_AT_BASE_URL");
            String base = uri.toASCIIString().replaceAll("/+$", "");
            return base.endsWith("/api/v1") ? base : base + "/api/v1";
        } catch (IllegalArgumentException e) {
            // The invalid URI might itself contain credentials. Never include its value.
            throw invalid("CDS_AT_BASE_URL");
        }
    }

    String validateDevice(String value) {
        if (value == null || value.isBlank() || value.length() > 255
                || value.chars().anyMatch(Character::isISOControl))
            throw invalid("HR_AttendanceDevices_ID / CDS_AT_REST_DEVICE_SN");
        return value.trim();
    }

    URI endpoint(String path) {
        return URI.create(baseUrl + path);
    }

    String markingsEndpoint(String device) {
        // Escape the OData string literal, then URL-encode the full filter.
        String filter = "Device_SN eq '" + validateDevice(device).replace("'", "''") + "'";
        return "/models/I_Attendance?$filter=" + URLEncoder.encode(filter, StandardCharsets.UTF_8);
    }

    JSONObject authenticationBody() {
        JSONObject parameters = new JSONObject();
        parameters.put("clientId", remoteClientId);
        parameters.put("roleId", remoteRoleId);
        parameters.put("organizationId", remoteOrgId);
        parameters.put("warehouseId", remoteWarehouseId);
        parameters.put("language", language);
        JSONObject body = new JSONObject();
        body.put("userName", userName);
        body.put("password", password);
        body.put("parameters", parameters);
        return body;
    }

    private static IllegalArgumentException invalid(String key) {
        return new IllegalArgumentException("Attendance REST: configuración ausente o inválida: " + key);
    }
}
