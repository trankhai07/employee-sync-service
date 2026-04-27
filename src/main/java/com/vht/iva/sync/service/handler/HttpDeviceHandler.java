package com.vht.iva.sync.service.handler;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.service.ResultApplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.time.Year;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class HttpDeviceHandler implements DeviceHandler {

    private final RestTemplate restTemplate;
    private final ResultApplier resultApplier;

    private static final String SUCCESS_STATUS = "Add face successfully";
    private static final String ENDPOINT = "/api/face/add_face";

    @Override
    public boolean handle(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
                          Map<String, String> usernameToEmployeeId, String jobId) {
        try {
            MultiValueMap<String, Object> formData = buildFormData(batch);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            String url = "http://" + group.getCamAppAddr() + ENDPOINT;
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url, new HttpEntity<>(formData, headers), String.class);

            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                log.warn("[job={}] HTTP non-2xx from device {}: {}", jobId, device.getId(), response.getStatusCode());
                return false;
            }

            JSONObject info = new JSONObject(response.getBody());
            String status = info.optString("status", "");

            if (SUCCESS_STATUS.equals(status)) {
                resultApplier.apply(info, device.getId(), "detail", usernameToEmployeeId);
                return true;
            }

            log.warn("[job={}] Device {} returned status: '{}'", jobId, device.getId(), status);
            resultApplier.markAllFailed(device.getId(), usernameToEmployeeId);
            return false;

        } catch (Exception e) {
            log.error("[job={}] HTTP error for device {}: {}", jobId, device.getId(), e.getMessage());
            return false;
        }
    }

    private MultiValueMap<String, Object> buildFormData(List<Employee> batch) {
        MultiValueMap<String, Object> formData = new LinkedMultiValueMap<>();
        int currentYear = Year.now().getValue();

        JSONArray metadataArray = new JSONArray();
        for (Employee emp : batch) {
            String username = emp.getUsername();
            String imageId = username + "1";
            String imageUrl = imageId + ".jpg";

            int age = (emp.getYearOfBirth() != null && emp.getYearOfBirth() > 0)
                    ? currentYear - emp.getYearOfBirth() : 0;

            JSONObject tagInfo = new JSONObject()
                    .put("tag_id", "")
                    .put("tag_name", "")
                    .put("tag_for_person_type", "None")
                    .put("category", "")
                    .put("hash_id", "");

            JSONObject entry = new JSONObject()
                    .put("action", "FaceRegistration")
                    .put("age", age)
                    .put("email", emp.getEmail() != null ? emp.getEmail() : "")
                    .put("gender", emp.getGender() != null ? emp.getGender() : "")
                    .put("image", new JSONArray().put(
                            new JSONObject().put("id", imageId).put("url", imageUrl)))
                    .put("person_id", username)
                    .put("person_name", emp.getFullName() != null ? emp.getFullName() : "")
                    .put("tag_info", tagInfo);

            metadataArray.put(entry);

            if (emp.getAvatarFile() != null && !emp.getAvatarFile().isBlank()) {
                byte[] imageBytes = Base64.getDecoder().decode(emp.getAvatarFile());
                final String fileName = imageUrl;
                formData.add(fileName, new ByteArrayResource(imageBytes) {
                    @Override
                    public String getFilename() {
                        return fileName;
                    }
                });
            }
        }

        formData.add("metadata", metadataArray.toString());
        return formData;
    }
}
