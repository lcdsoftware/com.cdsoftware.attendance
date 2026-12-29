package com.cdsoftware.lirion.attendance.process;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Isolated tests. No credentials, database, or network access. */
class AttendanceRestConfigTest {
    private static final int LOCAL_CLIENT = 42;
    private static final String ENV_NAME = "CDS_AT_REST_SECRET_42_TEST";

    private Map<String, String> settings() {
        Map<String,String> s = new HashMap<>();
        s.put("CDS_AT_BASE_URL", "https://example.invalid/erp/");
        s.put("CDS_AT_REST_USERNAME", "integration-test");
        s.put("CDS_AT_REST_PASSWORD_ENV", ENV_NAME);
        s.put("CDS_AT_REST_CLIENT_ID", "1");
        s.put("CDS_AT_REST_ROLE_ID", "2");
        s.put("CDS_AT_REST_ORG_ID", "0");
        s.put("CDS_AT_REST_WAREHOUSE_ID", "0");
        s.put("CDS_AT_REST_LANGUAGE", "es_CL");
        s.put("CDS_AT_REST_DEVICE_SN", "TEST-DEVICE");
        return s;
    }

    private AttendanceRestConfig load(Map<String,String> s) {
        return AttendanceRestConfig.load(LOCAL_CLIENT, s::get,
                key -> ENV_NAME.equals(key) ? "dummy-test-only" : null);
    }

    @Test void buildsConfiguredHttpsEndpointAndContext() {
        AttendanceRestConfig c = load(settings());
        assertEquals("https://example.invalid/erp/api/v1/auth/tokens", c.endpoint("/auth/tokens").toString());
        assertEquals("integration-test", c.authenticationBody().getString("userName"));
        assertEquals("dummy-test-only", c.authenticationBody().getString("password"));
        assertEquals(2, c.authenticationBody().getJSONObject("parameters").getInt("roleId"));
        assertEquals(0, c.authenticationBody().getJSONObject("parameters").getInt("organizationId"));
    }

    @Test void preventsDuplicateApiPath() {
        Map<String,String> s=settings(); s.put("CDS_AT_BASE_URL","https://example.invalid/api/v1/");
        assertEquals("https://example.invalid/api/v1/auth/tokens",load(s).endpoint("/auth/tokens").toString());
    }

    @Test void rejectsMissingConfiguration() {
        for (String key : settings().keySet()) {
            if ("CDS_AT_REST_DEVICE_SN".equals(key)) continue;
            Map<String,String> s=settings(); s.remove(key);
            assertThrows(IllegalArgumentException.class, () -> load(s), key);
        }
    }

    @Test void rejectsInsecureOrCredentialBearingUrl() {
        for (String url : new String[] {"http://example.invalid", "https://u:p@example.invalid", "file:///tmp/x",
                "https://example.invalid/?secret=test", "https://example.invalid/#x"}) {
            Map<String,String> s=settings(); s.put("CDS_AT_BASE_URL",url);
            Exception e=assertThrows(IllegalArgumentException.class, () -> load(s));
            assertFalse(e.getMessage().contains(url));
        }
    }

    @Test void refusesPrivilegedDefaultAndOtherTenantSecret() {
        Map<String,String> s=settings(); s.put("CDS_AT_REST_USERNAME","superuser");
        assertThrows(IllegalArgumentException.class, () -> load(s));
        Map<String,String> other=settings(); other.put("CDS_AT_REST_PASSWORD_ENV","CDS_AT_REST_SECRET_43_TEST");
        assertThrows(IllegalArgumentException.class,
                () -> AttendanceRestConfig.load(LOCAL_CLIENT, other::get, key -> "dummy"));
        Map<String,String> outside=settings(); outside.put("CDS_AT_REST_PASSWORD_ENV","DATABASE_PASSWORD");
        assertThrows(IllegalArgumentException.class,
                () -> AttendanceRestConfig.load(LOCAL_CLIENT, outside::get, key -> "dummy"));
    }

    @Test void rejectsMissingSecretAndInvalidIds() {
        assertThrows(IllegalArgumentException.class,
                () -> AttendanceRestConfig.load(LOCAL_CLIENT, settings()::get, key -> null));
        assertThrows(IllegalArgumentException.class,
                () -> AttendanceRestConfig.load(0, settings()::get, key -> "dummy"));
        Map<String,String> s=settings(); s.put("CDS_AT_REST_ROLE_ID","0");
        assertThrows(IllegalArgumentException.class, () -> load(s));
    }

    @Test void escapesODataLiteralAndRejectsMissingDevice() {
        AttendanceRestConfig c=load(settings());
        String path=c.markingsEndpoint("A'B & C");
        String filter=URLDecoder.decode(path.substring(path.indexOf('=')+1),StandardCharsets.UTF_8);
        assertEquals("Device_SN eq 'A''B & C'",filter);
        assertThrows(IllegalArgumentException.class, () -> c.validateDevice(null));
        assertThrows(IllegalArgumentException.class, () -> c.validateDevice("A\nB"));
    }
}
