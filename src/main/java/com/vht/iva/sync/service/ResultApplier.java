package com.vht.iva.sync.service;

import com.vht.iva.sync.model.FaceDepotEmployee;
import com.vht.iva.sync.repository.FaceDepotEmployeeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class ResultApplier {

    private final FaceDepotEmployeeRepository faceDepotEmployeeRepository;

    /**
     * Parses device response and upserts FaceDepotEmployee sync status per employee.
     *
     * @param responseBody         JSON response from device
     * @param deviceId             target device ID
     * @param detailKey            key in JSON containing the details array ("detail" for HTTP, "message" for MQTT)
     * @param usernameToEmployeeId map of username/personId → employeeId
     */
    public void apply(JSONObject responseBody, String deviceId, String detailKey,
                      Map<String, String> usernameToEmployeeId) {
        JSONArray details = responseBody.optJSONArray(detailKey);
        if (details == null) {
            log.warn("No '{}' array in response for device {} — marking all failed", detailKey, deviceId);
            markAllFailed(deviceId, usernameToEmployeeId);
            return;
        }

        for (int i = 0; i < details.length(); i++) {
            JSONObject person = details.optJSONObject(i);
            if (person == null) continue;

            String personId = person.optString("person_id", "");
            String personName = person.optString("person_name", "");
            boolean hasSuccess = false;

            JSONArray images = person.optJSONArray("image");
            if (images != null) {
                for (int j = 0; j < images.length(); j++) {
                    JSONObject image = images.optJSONObject(j);
                    if (image == null) continue;
                    // Empty code means the image was accepted successfully
                    String code = image.optString("code", "");
                    if (code.isBlank()) {
                        hasSuccess = true;
                        break;
                    }
                }
            }

            log.debug("Person {} ({}): sync={}", personId, personName, hasSuccess);

            String employeeId = usernameToEmployeeId.get(personId);
            if (employeeId != null) {
                upsertStatus(deviceId, employeeId, hasSuccess, null);
            } else {
                log.warn("personId '{}' not found in usernameToEmployeeId map", personId);
            }
        }
    }

    public void markOne(String deviceId, String employeeId, boolean success) {
        upsertStatus(deviceId, employeeId, success, null);
    }

    public void markOne(String deviceId, String employeeId, boolean success, String errorMessage) {
        upsertStatus(deviceId, employeeId, success, errorMessage);
    }

    public void markDeleted(String deviceId, String employeeId) {
        upsertStatus(deviceId, employeeId, null, null);
    }

    public void markAllFailed(String deviceId, Map<String, String> usernameToEmployeeId) {
        usernameToEmployeeId.values().forEach(employeeId -> upsertStatus(deviceId, employeeId, false, null));
    }

    private void upsertStatus(String deviceId, String employeeId, Boolean sync, String errorMessage) {
        Optional<FaceDepotEmployee> existing =
                faceDepotEmployeeRepository.findByDeviceIdAndEmployeeId(deviceId, employeeId);

        FaceDepotEmployee record = existing.orElseGet(() -> {
            FaceDepotEmployee f = new FaceDepotEmployee();
            f.setDeviceId(deviceId);
            f.setEmployeeId(employeeId);
            f.setCreateDate(new Date());
            return f;
        });

        record.setSync(sync);
        record.setErrorMessage(Boolean.TRUE.equals(sync) ? null : errorMessage);
        record.setLastModified(new Date());
        faceDepotEmployeeRepository.save(record);
    }
}
