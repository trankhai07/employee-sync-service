package com.vht.iva.sync.service.handler;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.service.ResultApplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class HttpDeviceHandler implements DeviceHandler {

    private final RestTemplate restTemplate;
    private final ResultApplier resultApplier;

    private static final String SUCCESS_STATUS = "Add face successfully";

    @Override
    public boolean handle(DeviceIVA device, List<Employee> batch,
                          Map<String, String> usernameToEmployeeId, String jobId) {
        try {
            MultiValueMap<String, Object> formData = buildFormData(device, batch);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            String url = "http://" + device.getIpDevice() + "/api/face/add"; // TODO: confirm endpoint path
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

    private MultiValueMap<String, Object> buildFormData(DeviceIVA device, List<Employee> batch) {
        // TODO: implement generateFaceFormsMultipleEmployees
        // Add employee faceFeatures / image data as multipart parts
        MultiValueMap<String, Object> formData = new LinkedMultiValueMap<>();
        formData.add("username", device.getCamUsername());
        formData.add("password", device.getCamPassword());
        for (Employee emp : batch) {
            // TODO: add face data per employee (faceFeatures, image bytes, maNV)
            formData.add("employee_id", emp.getMaNV());
        }
        return formData;
    }
}
