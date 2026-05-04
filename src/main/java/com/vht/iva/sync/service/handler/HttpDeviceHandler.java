package com.vht.iva.sync.service.handler;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.service.ResultApplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;

import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.time.Year;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;

@Slf4j
@Component
@RequiredArgsConstructor
public class HttpDeviceHandler implements DeviceHandler {

    private final RestTemplate restTemplate;
    private final ResultApplier resultApplier;

    static final String CGI_ENDPOINT = "/cgi-bin/jvsweb.cgi?cmd=parameter";

    /** Fetches and returns the access token for a device. Call once per device session. */
    public String acquireToken(GroupDeviceIVA group, String jobId, String deviceId) {
        return fetchToken("http://" + group.getCamAppAddr(), "admin", "7c1488b6367a399d05b6fb00a6b5751d", jobId, deviceId);
    }

    /** Handle a batch using a pre-fetched token (no extra fetchToken call). */
    public int handle(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
                      Map<String, String> usernameToEmployeeId, String jobId, String token) {
        String baseUrl = "http://" + group.getCamAppAddr();
        int successCount = 0;
        int currentYear = Year.now().getValue();
        for (Employee emp : batch) {
            String error = addPerson(baseUrl, token, emp, currentYear, device.getId(), jobId);
            boolean success = error == null;
            if (success) successCount++;
            String employeeId = usernameToEmployeeId.get(emp.getUsername());
            if (employeeId != null) {
                resultApplier.markOne(device.getId(), employeeId, success, error);
            }
        }
        return successCount;
    }

    /** Backward-compat wrapper: fetches token then delegates to handle(..., token). */
    @Override
    public int handle(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
                      Map<String, String> usernameToEmployeeId, String jobId) {
        try {
            String token = acquireToken(group, jobId, device.getId());
            return handle(device, group, batch, usernameToEmployeeId, jobId, token);
        } catch (Exception e) {
            log.error("[job={}] Cannot fetch token for device {}: {}", jobId, device.getId(), e.getMessage());
            return -1;
        }
    }

    String fetchToken(String baseUrl, String username, String password, String jobId, String deviceId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        JSONObject body = new JSONObject()
                .put("uri", "/system/account/login_in")
                .put("param", new JSONObject()
                        .put("username", username)
                        .put("password", password));

        ResponseEntity<String> response;
        try {
            log.info("baseUrl={}", baseUrl);
            response = restTemplate.exchange(
                    baseUrl + CGI_ENDPOINT, HttpMethod.POST,
                    new HttpEntity<>(body.toString(), headers), String.class);
        } catch (HttpStatusCodeException e) {
            throw new RuntimeException(
                    String.format("[job=%s] Token request failed for device %s: HTTP %s", jobId, deviceId, e.getStatusCode()));
        }

        if (response.getBody() == null) {
            throw new RuntimeException(
                    String.format("[job=%s] Token request failed for device %s: empty body", jobId, deviceId));
        }

        JSONObject json = new JSONObject(response.getBody());
        int code = json.optInt("code", -1);
        log.info("[job={}] fetchToken device={} → code={} body={}", jobId, deviceId, code, response.getBody());
        JSONObject result = json.optJSONObject("result");
        String token = result != null ? result.optString("access_token", null) : null;
        if (token == null || token.isBlank()) {
            throw new RuntimeException(
                    String.format("[job=%s] Empty access_token for device %s: code=%d", jobId, deviceId, code));
        }
        return token;
    }

    // Returns null on success, error message string on failure
    private String addPerson(String baseUrl, String token, Employee emp,
                             int currentYear, String deviceId, String jobId) {
        try {
            String photo = fetchBase64Photo(emp.getAvatarFile());
            int age = parseAge(emp.getYearOfBirth(), currentYear);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("access_token", token);

            JSONObject body = new JSONObject()
                    .put("uri", "/person/add")
                    .put("param", new JSONObject()
                            .put("pid", emp.getUsername())
                            .put("name", emp.getUsername())
                            .put("gender", emp.getGender())
                            .put("age", age)
                            .put("department", emp.getDepartmentId() != null ? emp.getDepartmentId() : "")
                            .put("phone",  emp.getPhone())
                            .put("photo", photo)
                            .put("category", 1));

            ResponseEntity<String> response = restTemplate.postForEntity(
                    baseUrl + CGI_ENDPOINT, new HttpEntity<>(body.toString(), headers), String.class);

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                String msg = "HTTP " + response.getStatusCode();
                log.warn("[job={}] personAdd non-2xx for employee {} on device {}: {}", jobId, emp.getUsername(), deviceId, msg);
                return msg;
            }

            JSONObject json = new JSONObject(response.getBody());
            int code = json.optInt("code", -1);
            log.info("[job={}] personAdd employee={} device={} → code={} body={}",
                    jobId, emp.getUsername(), deviceId, code, response.getBody());
            if (code != 0) {
                String responseBody = response.getBody();
                if (responseBody != null && responseBody.toLowerCase().contains("uuid already exists")) {
                    log.info("[job={}] personAdd employee={} device={} → already exists, treating as success", jobId, emp.getUsername(), deviceId);
                    return null;
                }
                String msg = "code=" + code + " body=" + responseBody;
                log.warn("[job={}] personAdd failed for employee {} on device {}: {}", jobId, emp.getUsername(), deviceId, msg);
                return msg;
            }
            return null;
        } catch (Exception e) {
            log.error("[job={}] Error adding employee {} to device {}: {}", jobId, emp.getUsername(), deviceId, e.getMessage());
            return e.getMessage();
        }
    }

    /** Delete a batch using a pre-fetched token (no extra fetchToken call). */
    public int handleDelete(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
                             Map<String, String> usernameToEmployeeId, String jobId, String token) {
        String baseUrl = "http://" + group.getCamAppAddr();
        int successCount = 0;
        for (Employee emp : batch) {
            String error = deletePerson(baseUrl, token, emp, device.getId(), jobId);
            boolean deleted = (error == null);
            if (deleted) successCount++;
            String employeeId = usernameToEmployeeId.get(emp.getUsername());
            if (employeeId != null) {
                if (deleted) {
                    resultApplier.markDeleted(device.getId(), employeeId);
                } else {
                    resultApplier.markOne(device.getId(), employeeId, false, error);
                }
            }
        }
        return successCount;
    }

    /** Backward-compat wrapper: fetches token then delegates to handleDelete(..., token). */
    public int handleDelete(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
                             Map<String, String> usernameToEmployeeId, String jobId) {
        try {
            String token = acquireToken(group, jobId, device.getId());
            return handleDelete(device, group, batch, usernameToEmployeeId, jobId, token);
        } catch (Exception e) {
            log.error("[job={}] Cannot fetch token for device {}: {}", jobId, device.getId(), e.getMessage());
            return -1;
        }
    }

    private String deletePerson(String baseUrl, String token, Employee emp, String deviceId, String jobId) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("access_token", token);

            JSONObject body = new JSONObject()
                    .put("uri", "/person/delete")
                    .put("param", new JSONObject()
                            .put("pid", emp.getUsername()));

            ResponseEntity<String> response = restTemplate.postForEntity(
                    baseUrl + CGI_ENDPOINT, new HttpEntity<>(body.toString(), headers), String.class);

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                String msg = "HTTP " + response.getStatusCode();
                log.warn("[job={}] personDelete non-2xx for employee {} on device {}: {}",
                        jobId, emp.getUsername(), deviceId, msg);
                return msg;
            }

            JSONObject json = new JSONObject(response.getBody());
            int code = json.optInt("code", -1);
            log.info("[job={}] personDelete employee={} device={} → code={} body={}",
                    jobId, emp.getUsername(), deviceId, code, response.getBody());
            if (code != 0) {
                String msg = "code=" + code + " body=" + response.getBody();
                log.warn("[job={}] personDelete failed for employee {} on device {}: {}",
                        jobId, emp.getUsername(), deviceId, msg);
                return msg;
            }
            return null;
        } catch (Exception e) {
            log.error("[job={}] Error deleting employee {} from device {}: {}",
                    jobId, emp.getUsername(), deviceId, e.getMessage());
            return e.getMessage();
        }
    }

    String fetchBase64Photo(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) return "";
        try {
            URLConnection conn = URI.create(avatarUrl).toURL().openConnection();
            conn.setConnectTimeout(5_000);
            conn.setReadTimeout(10_000);
            try (InputStream in = conn.getInputStream()) {
                return Base64.getEncoder().encodeToString(in.readAllBytes());
            }
        } catch (Exception e) {
            log.warn("Failed to fetch photo from {}: {}", avatarUrl, e.getMessage());
        }
        return "";
    }

    int parseAge(String yearOfBirth, int currentYear) {
        if (yearOfBirth == null || yearOfBirth.isBlank()) return 0;
        try {
            int year = Integer.parseInt(yearOfBirth.trim());
            return year > 0 ? currentYear - year : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Fetches all person PIDs currently stored on the device via /person/list (paginated).
     * Uses a pre-fetched token — no extra fetchToken call.
     */
    public Set<String> fetchPersonPids(GroupDeviceIVA group, String jobId, String deviceId, String token) {
        String baseUrl = "http://" + group.getCamAppAddr();

        Set<String> pids = new HashSet<>();
        int pageNum = 1;
        final int pageSize = 32;

        while (true) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("access_token", token);

            JSONObject body = new JSONObject()
                    .put("uri", "/person/list")
                    .put("param", new JSONObject()
                            .put("channelid", 1)
                            .put("page_num", pageNum)
                            .put("page_size", pageSize));

            ResponseEntity<String> response;
            try {
                response = restTemplate.exchange(
                        baseUrl + CGI_ENDPOINT, HttpMethod.POST,
                        new HttpEntity<>(body.toString(), headers), String.class);
            } catch (Exception e) {
                log.warn("[job={}] /person/list page {} failed for device {}: {}", jobId, pageNum, deviceId, e.getMessage());
                break;
            }

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) break;

            JSONObject json = new JSONObject(response.getBody());
            if (json.optInt("code", -1) != 0) {
                log.warn("[job={}] /person/list page {} device {} returned code={}", jobId, pageNum, deviceId, json.optInt("code"));
                break;
            }

            JSONObject result = json.optJSONObject("result");
            if (result == null) break;

            int total = result.optInt("total", 0);
            JSONArray list = result.optJSONArray("list");
            if (list == null || list.length() == 0) break;

            for (int i = 0; i < list.length(); i++) {
                JSONObject person = list.optJSONObject(i);
                if (person != null) {
                    // pid = username (set during /person/add); name is also username as fallback
                    String pid  = person.optString("pid",  "").trim();
                    String name = person.optString("name", "").trim();
                    if (!pid.isBlank())  pids.add(pid);
                    if (!name.isBlank()) pids.add(name);
                }
            }

            log.debug("[job={}] /person/list device={} page={}: {}/{}", jobId, deviceId, pageNum, pids.size(), total);
            if (pids.size() >= total || list.length() < pageSize) break;
            pageNum++;
        }

        log.info("[job={}] Device {} person list fetched: {} persons", jobId, deviceId, pids.size());
        return pids;
    }

    /** Backward-compat wrapper: fetches token then calls fetchPersonPids(..., token). */
    public Set<String> fetchPersonPids(GroupDeviceIVA group, String jobId, String deviceId) {
        String token = acquireToken(group, jobId, deviceId);
        return fetchPersonPids(group, jobId, deviceId, token);
    }

}
