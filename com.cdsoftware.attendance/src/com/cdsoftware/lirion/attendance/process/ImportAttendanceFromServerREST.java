/**********************************************************************
 * This file is part of iDempiere ERP Open Source                      *
 * http://www.idempiere.org                                            *
 *                                                                     *
 * Copyright (C) Contributors                                          *
 *                                                                     *
 * This program is free software; you can redistribute it and/or       *
 * modify it under the terms of the GNU General Public License         *
 * as published by the Free Software Foundation; either version 2      *
 * of the License, or (at your option) any later version.              *
 *                                                                     *
 * This program is distributed in the hope that it will be useful,     *
 * but WITHOUT ANY WARRANTY; without even the implied warranty of      *
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the        *
 * GNU General Public License for more details.                        *
 *                                                                     *
 * You should have received a copy of the GNU General Public License   *
 * along with this program; if not, write to the Free Software         *
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,          *
 * MA 02110-1301, USA.                                                 *
 *                                                                     *
 * Contributors:                                                       *
 * - Casa del Software                                                 *
 **********************************************************************/
package com.cdsoftware.lirion.attendance.process;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.Date;

import org.compiere.model.MRole;
import org.compiere.model.MSysConfig;
import org.compiere.process.ProcessInfoParameter;
import org.compiere.process.SvrProcess;
import org.compiere.util.Env;
import org.json.JSONArray;
import org.json.JSONObject;

import com.cdsoftware.lirion.attendance.model.X_HR_AttendanceDevices;
import com.cdsoftware.lirion.attendance.model.X_I_Attendance;

/**
 * Imports markings from a configured central REST server into local I_Attendance.
 * Credentials are resolved only at runtime; missing configuration fails closed.
 *
 * @author Casa del Software
 */
@org.adempiere.base.annotation.Process
public class ImportAttendanceFromServerREST extends SvrProcess {
    private int p_Attendance_Device;

    @Override
    protected void prepare() {
        for (ProcessInfoParameter parameter : getParameter()) {
            if ("HR_AttendanceDevices_ID".equals(parameter.getParameterName())
                    && parameter.getParameter() != null)
                p_Attendance_Device = parameter.getParameterAsInt();
        }
    }

    @Override
    protected String doIt() throws Exception {
        int clientId = getAD_Client_ID();
        int orgId = Env.getAD_Org_ID(getCtx());
        MRole role = MRole.getDefault(getCtx(), false);
        if (clientId <= 0 || !role.isClientAccess(clientId, true)
                || !role.isOrgAccess(orgId, true)
                || !role.isTableAccess(X_I_Attendance.Table_ID, false))
            throw new SecurityException("Attendance REST: acceso local no autorizado.");

        AttendanceRestConfig config = AttendanceRestConfig.load(clientId,
                key -> MSysConfig.getValue(key, "", clientId, orgId), System::getenv);
        String deviceSn;
        if (p_Attendance_Device > 0) {
            X_HR_AttendanceDevices device = new X_HR_AttendanceDevices(getCtx(), p_Attendance_Device, get_TrxName());
            if (device.get_ID() <= 0 || !device.isActive() || device.getAD_Client_ID() != clientId
                    || !role.isOrgAccess(device.getAD_Org_ID(), false)
                    || !role.isTableAccess(X_HR_AttendanceDevices.Table_ID, true)
                    || !role.isRecordAccess(X_HR_AttendanceDevices.Table_ID, device.get_ID(), true))
                throw new SecurityException("Attendance REST: dispositivo no autorizado.");
            deviceSn = config.validateDevice(device.getDevice_SN());
        } else {
            deviceSn = config.validateDevice(config.deviceSerial);
        }

        // No authentication or external connection before local scope and configuration checks.
        String token = authenticate(config);
        JSONArray remoteData = queryRemoteAttendanceData(config, deviceSn, token);
        for (int i = 0; i < remoteData.length(); i++) {
            try {
                JSONObject row = remoteData.getJSONObject(i);
                if (!deviceSn.equals(row.optString("Device_SN", "")))
                    throw new IllegalArgumentException("Unexpected device");
                saveAttendanceData(row);
            } catch (RuntimeException failure) {
                // Never log the remote record, which may contain employee and biometric data.
                throw new IllegalStateException("Attendance REST: no se pudo guardar el registro " + (i + 1)
                        + " (" + failure.getClass().getSimpleName() + ").");
            }
        }
        return "Proceso completado satisfactoriamente. Registros: " + remoteData.length();
    }

    private static HttpURLConnection open(AttendanceRestConfig config, String endpoint, String method)
            throws Exception {
        HttpURLConnection connection = (HttpURLConnection) config.endpoint(endpoint).toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(60000);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Accept", "application/json");
        return connection;
    }

    private static String readBody(HttpURLConnection connection) throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                connection.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder body = new StringBuilder();
            char[] buffer = new char[8192];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                if (body.length() + count > 32 * 1024 * 1024)
                    throw new IllegalStateException("Attendance REST: respuesta demasiado grande.");
                body.append(buffer, 0, count);
            }
            return body.toString();
        }
    }

    private static String authenticate(AttendanceRestConfig config) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = open(config, "/auth/tokens", "POST");
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setDoOutput(true);
            byte[] payload = config.authenticationBody().toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payload);
            } finally {
                java.util.Arrays.fill(payload, (byte) 0);
            }
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK)
                throw new SafeRestException("Attendance REST: autenticación rechazada (HTTP " + status + ").");
            String token = new JSONObject(readBody(connection)).optString("token", "");
            if (token.isBlank() || token.indexOf('\r') >= 0 || token.indexOf('\n') >= 0)
                throw new SafeRestException("Attendance REST: respuesta de autenticación inválida.");
            return token;
        } catch (SafeRestException e) {
            throw e;
        } catch (Exception e) {
            // Remote bodies, URL, credentials and tokens must not appear in process logs.
            throw new SafeRestException("Attendance REST: fallo de autenticación (" + e.getClass().getSimpleName() + ").");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static JSONArray queryRemoteAttendanceData(AttendanceRestConfig config, String deviceSn,
            String token) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = open(config, config.markingsEndpoint(deviceSn), "GET");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK)
                throw new SafeRestException("Attendance REST: consulta rechazada (HTTP " + status + ").");
            return new JSONObject(readBody(connection)).getJSONArray("records");
        } catch (SafeRestException e) {
            throw e;
        } catch (Exception e) {
            throw new SafeRestException("Attendance REST: fallo de consulta (" + e.getClass().getSimpleName() + ").");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static final class SafeRestException extends Exception {
        private static final long serialVersionUID = 1L;
        private SafeRestException(String message) { super(message); }
    }

    private void saveAttendanceData(JSONObject jsonObject) {
        X_I_Attendance attendance = new X_I_Attendance(getCtx(), 0, get_TrxName());
        attendance.setHR_ClockCode(jsonObject.optString("HR_ClockCode", null));
        attendance.setFull_Name(jsonObject.optString("Full_Name", null));
        attendance.setDepartment(jsonObject.optString("Department", null));
        attendance.setDate_Stamp(parseTimestamp(jsonObject.optString("Date_Stamp", null)));
        attendance.setTime_Stamp(parseTimestamp(jsonObject.optString("Time_Stamp", null)));
        attendance.setAttendance_Status(jsonObject.optString("Attendance_Status", null));
        attendance.setDevice_Name(jsonObject.optString("Device_Name", null));
        attendance.setDevice_SN(jsonObject.optString("Device_SN", null));
        attendance.setAuth_Method(jsonObject.optString("Auth_Method", null));
        attendance.setTemperature(jsonObject.optString("Temperature", null));
        attendance.setSkin_Temperature(jsonObject.optString("Skin_Temperature", null));
        attendance.setFace_Mask(jsonObject.optString("Face_Mask", null));
        attendance.setAuth_Result(jsonObject.optString("Auth_Result", null));
        attendance.setID_Card(jsonObject.optString("ID_Card", null));
        attendance.setCard_Reader(jsonObject.optString("Card_Reader", null));
        attendance.setDirection(jsonObject.optString("Direction", null));
        attendance.setI_Attendance_UU(jsonObject.optString("uid", null));
        attendance.saveEx();
    }

    // Preserve the existing date interpretation; do not log values from attendance records.
    private Timestamp parseTimestamp(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) return null;
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
            format.setLenient(false);
            Date parsedDate = format.parse(dateStr);
            return new Timestamp(parsedDate.getTime());
        } catch (Exception e) {
            throw new IllegalArgumentException("Attendance REST: fecha inválida.");
        }
    }
}
