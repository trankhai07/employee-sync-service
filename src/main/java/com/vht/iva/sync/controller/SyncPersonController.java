package com.vht.iva.sync.controller;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.repository.DeviceIVARepository;
import com.vht.iva.sync.repository.EmployeeRepository;
import com.vht.iva.sync.repository.GroupDeviceIVARepository;
import com.vht.iva.sync.service.handler.HttpDeviceHandler;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

@Slf4j
@RestController
@RequestMapping("/api/sync/employee/person")
@RequiredArgsConstructor
public class SyncPersonController {

    private final EmployeeRepository employeeRepository;
    private final DeviceIVARepository deviceIVARepository;
    private final GroupDeviceIVARepository groupDeviceIVARepository;
    private final HttpDeviceHandler httpDeviceHandler;
    private final MongoTemplate mongoTemplate;

    @Data
    public static class PersonActionRequest {
        private String employeeId;
        private String deviceId;
    }

    @Data
    public static class PersonActionResponse {
        private boolean success;
        private String message;
    }

    @PostMapping("/resync")
    public ResponseEntity<PersonActionResponse> resync(@RequestBody PersonActionRequest req) {
        PersonActionResponse resp = new PersonActionResponse();
        try {
            Employee emp = resolve(req.getEmployeeId(), resp);
            if (emp == null) return ResponseEntity.badRequest().body(resp);

            DeviceIVA device = resolveDevice(req.getDeviceId(), resp);
            if (device == null) return ResponseEntity.badRequest().body(resp);

            GroupDeviceIVA group = resolveGroup(device, resp);
            if (group == null) return ResponseEntity.badRequest().body(resp);

            if (group.getCamAppAddr() == null || group.getCamAppAddr().isBlank()) {
                resp.setSuccess(false);
                resp.setMessage("camAppAddr is empty for device " + req.getDeviceId());
                return ResponseEntity.badRequest().body(resp);
            }

            Map<String, String> usernameMap = emp.getUsername() != null
                    ? Map.of(emp.getUsername(), emp.getId()) : Map.of();

            int result = executeWithRetry(
                    () -> httpDeviceHandler.handle(device, group, List.of(emp), usernameMap, "manual-resync"),
                    req.getDeviceId(), req.getEmployeeId());
            resp.setSuccess(result >= 0);
            resp.setMessage(result >= 0 ? "Sync thành công" : "Sync thất bại");

        } catch (Exception e) {
            log.error("Resync failed: {}", e.getMessage());
            resp.setSuccess(false);
            resp.setMessage(e.getMessage());
        }
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/delete")
    public ResponseEntity<PersonActionResponse> delete(@RequestBody PersonActionRequest req) {
        PersonActionResponse resp = new PersonActionResponse();
        try {
            Employee emp = resolve(req.getEmployeeId(), resp);
            if (emp == null) return ResponseEntity.badRequest().body(resp);

            DeviceIVA device = resolveDevice(req.getDeviceId(), resp);
            if (device == null) return ResponseEntity.badRequest().body(resp);

            GroupDeviceIVA group = resolveGroup(device, resp);
            if (group == null) return ResponseEntity.badRequest().body(resp);

            if (group.getCamAppAddr() == null || group.getCamAppAddr().isBlank()) {
                resp.setSuccess(false);
                resp.setMessage("camAppAddr is empty for device " + req.getDeviceId());
                return ResponseEntity.badRequest().body(resp);
            }

            Map<String, String> usernameMap = emp.getUsername() != null
                    ? Map.of(emp.getUsername(), emp.getId()) : Map.of();

            int result = httpDeviceHandler.handleDelete(device, group, List.of(emp), usernameMap, "manual-delete");
            resp.setSuccess(result >= 0);
            resp.setMessage(result >= 0 ? "Xóa thành công" : "Xóa thất bại");

        } catch (Exception e) {
            log.error("Delete failed: {}", e.getMessage());
            resp.setSuccess(false);
            resp.setMessage(e.getMessage());
        }
        return ResponseEntity.ok(resp);
    }

    private static final int MAX_RETRIES = 3;

    private int executeWithRetry(IntSupplier action, String deviceId, String employeeId) {
        long backoff = 2_000L;
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                int result = action.getAsInt();
                if (result >= 0) return result;
                log.warn("Resync device={} employee={} retry {}/{}: handler returned fatal error",
                        deviceId, employeeId, attempt + 1, MAX_RETRIES);
            } catch (Exception e) {
                log.warn("Resync device={} employee={} retry {}/{}: {}",
                        deviceId, employeeId, attempt + 1, MAX_RETRIES, e.getMessage());
            }
            if (attempt < MAX_RETRIES - 1) {
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return -1;
                }
                backoff *= 2;
            }
        }
        log.error("Resync device={} employee={} failed after {} retries", deviceId, employeeId, MAX_RETRIES);
        return -1;
    }

    private Employee resolve(String employeeId, PersonActionResponse resp) {
        if (employeeId == null || employeeId.isBlank()) {
            resp.setSuccess(false);
            resp.setMessage("employeeId is required");
            return null;
        }
        return employeeRepository.findById(employeeId).orElseGet(() -> {
            resp.setSuccess(false);
            resp.setMessage("Employee not found: " + employeeId);
            return null;
        });
    }

    private DeviceIVA resolveDevice(String deviceId, PersonActionResponse resp) {
        if (deviceId == null || deviceId.isBlank()) {
            resp.setSuccess(false);
            resp.setMessage("deviceId is required");
            return null;
        }
        // Production devices have auto-generated ObjectId _id; dev-seeded devices use plain strings.
        // Try ObjectId first, fall back to String.
        Object id;
        try {
            id = new ObjectId(deviceId);
        } catch (IllegalArgumentException e) {
            id = deviceId;
        }
        DeviceIVA device = mongoTemplate.findOne(
                    new Query(Criteria.where("_id").is(id)),
                    DeviceIVA.class);
        if (device == null) {
            resp.setSuccess(false);
            resp.setMessage("Device not found: " + deviceId);
        }
        return device;
    }

    private GroupDeviceIVA resolveGroup(DeviceIVA device, PersonActionResponse resp) {
        return groupDeviceIVARepository
                .findByGroupIdAndDeviceId(device.getGroupId(), device.getId())
                .orElseGet(() -> {
                    resp.setSuccess(false);
                    resp.setMessage("GroupDeviceIVA not found for device " + device.getId());
                    return null;
                });
    }
}
