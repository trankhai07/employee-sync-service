package com.vht.iva.sync.service;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.repository.GroupDeviceIVARepository;
import com.vht.iva.sync.service.handler.HttpDeviceHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceSyncWorker {

    private final GroupDeviceIVARepository groupDeviceIVARepository;
    private final EmployeePageReader pageReader;
    private final HttpDeviceHandler httpDeviceHandler;
    private final ResultApplier resultApplier;

    private static final int MAX_RETRIES = 5;
    long initialBackoffMs = 2_000L;

    public record WorkerResult(int success, int failed) {}

    public WorkerResult process(DeviceIVA device, List<String> groupIds, String departmentId, String jobId) {
        GroupDeviceIVA group = groupDeviceIVARepository
                .findByGroupIdAndDeviceId(device.getGroupId(), device.getId()).orElse(null);
        if (group == null) {
            log.warn("[job={}] GroupDeviceIVA not found for device {}", jobId, device.getId());
            return new WorkerResult(0, 0);
        }

        if (group.getCamAppAddr() == null || group.getCamAppAddr().isBlank()) {
            log.warn("[job={}] Device {} skipped — camAppAddr is empty", jobId, device.getId());
            return new WorkerResult(0, 0);
        }

        if (group.isMqttServer()) {
            log.info("[job={}] Device {} skipped — MQTT not enabled", jobId, device.getId());
            return new WorkerResult(0, 0);
        }
        log.info("[job={}] Device {} using HTTP protocol", jobId, device.getId());

        // Fetch token once — reused for all /person/add, /person/list calls on this device
        String token;
        try {
            token = httpDeviceHandler.acquireToken(group, jobId, device.getId());
        } catch (Exception e) {
            log.error("[job={}] Cannot fetch token for device {}: {}", jobId, device.getId(), e.getMessage());
            return new WorkerResult(0, 0);
        }

        // Accumulated across all pages — used for final verification via /person/list
        Map<String, String> allUsernameToEmployeeId = new HashMap<>();
        int success = 0;
        int failed = 0;
        String lastId = null;

        while (true) {
            List<Employee> batch = pageReader.nextPage(groupIds, departmentId, lastId);
            if (batch.isEmpty()) break;

            Map<String, String> usernameToEmployeeId = buildUsernameMap(batch);
            allUsernameToEmployeeId.putAll(usernameToEmployeeId);

            final String t = token;
            int batchSuccessCount = executeWithRetry(
                    () -> httpDeviceHandler.handle(device, group, batch, usernameToEmployeeId, jobId, t),
                    device.getId(), jobId);

            if (batchSuccessCount >= 0) {
                success += batchSuccessCount;
                failed += batch.size() - batchSuccessCount;
            } else {
                resultApplier.markAllFailed(device.getId(), usernameToEmployeeId);
                failed += batch.size();
            }

            lastId = batch.get(batch.size() - 1).getId();
        }

        // Verify via /person/list — ground truth of what is actually on the device.
        // For each pid/name in the device list, search the employee with matching username.
        // Only employees found this way are considered successfully synced.
        if (!allUsernameToEmployeeId.isEmpty()) {
            try {
                Set<String> devicePids = httpDeviceHandler.fetchPersonPids(group, jobId, device.getId(), token);
                success = 0;
                failed = 0;

                // Track which employees are confirmed on the device
                Set<String> syncedEmployeeIds = new HashSet<>();
                for (String pid : devicePids) {
                    // pid == username (as sent in /person/add)
                    String employeeId = allUsernameToEmployeeId.get(pid);
                    if (employeeId != null) {
                        resultApplier.markOne(device.getId(), employeeId, true, null);
                        syncedEmployeeIds.add(employeeId);
                        success++;
                    }
                }

                // Employees not found in device list → failed
                for (Map.Entry<String, String> entry : allUsernameToEmployeeId.entrySet()) {
                    if (!syncedEmployeeIds.contains(entry.getValue())) {
                        resultApplier.markOne(device.getId(), entry.getValue(), false,
                                "Không có trong danh sách thiết bị sau khi đồng bộ");
                        failed++;
                    }
                }

                log.info("[job={}] Device {} verified — success={}, failed={}", jobId, device.getId(), success, failed);
            } catch (Exception e) {
                log.warn("[job={}] /person/list verification failed for device {}: {} — keeping add-phase counts",
                        jobId, device.getId(), e.getMessage());
            }
        }

        log.info("[job={}] Device {} done — success={}, failed={}", jobId, device.getId(), success, failed);
        return new WorkerResult(success, failed);
    }

    // Returns last result of action; retries only when action returns -1 (fatal error)
    private int executeWithRetry(IntSupplier action, String deviceId, String jobId) {
        long backoff = initialBackoffMs;
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                int result = action.getAsInt();
                if (result >= 0) return result;
                log.warn("[job={}] Device {} retry {}/{}: handler returned fatal error", jobId, deviceId, attempt + 1, MAX_RETRIES);
            } catch (Exception e) {
                log.warn("[job={}] Device {} retry {}/{}: {}", jobId, deviceId, attempt + 1, MAX_RETRIES, e.getMessage());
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
        log.error("[job={}] Device {} failed after {} retries", jobId, deviceId, MAX_RETRIES);
        return -1;
    }

    private Map<String, String> buildUsernameMap(List<Employee> batch) {
        Map<String, String> map = new HashMap<>();
        for (Employee e : batch) {
            if (e.getUsername() != null) {
                map.put(e.getUsername(), e.getId());
            }
        }
        return map;
    }
}