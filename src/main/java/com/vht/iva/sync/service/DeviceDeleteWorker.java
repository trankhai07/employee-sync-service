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
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceDeleteWorker {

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

        int success = 0;
        int failed  = 0;
        String lastId = null;

        while (true) {
            List<Employee> batch = pageReader.nextPage(groupIds, departmentId, lastId);
            if (batch.isEmpty()) break;

            Map<String, String> usernameToEmployeeId = buildUsernameMap(batch);

            int batchResult = executeWithRetry(
                    () -> httpDeviceHandler.handleDelete(device, group, batch, usernameToEmployeeId, jobId),
                    device.getId(), jobId);

            if (batchResult >= 0) {
                success += batchResult;
                failed  += batch.size() - batchResult;
            } else {
                resultApplier.markAllFailed(device.getId(), usernameToEmployeeId);
                failed += batch.size();
            }

            lastId = batch.get(batch.size() - 1).getId();
        }

        log.info("[job={}] Device {} delete done — success={}, failed={}", jobId, device.getId(), success, failed);
        return new WorkerResult(success, failed);
    }

    private int executeWithRetry(IntSupplier action, String deviceId, String jobId) {
        long backoff = initialBackoffMs;
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                int result = action.getAsInt();
                if (result >= 0) return result;
                log.warn("[job={}] Device {} delete retry {}/{}: handler returned fatal error",
                        jobId, deviceId, attempt + 1, MAX_RETRIES);
            } catch (Exception e) {
                log.warn("[job={}] Device {} delete retry {}/{}: {}",
                        jobId, deviceId, attempt + 1, MAX_RETRIES, e.getMessage());
            }
            if (attempt < MAX_RETRIES - 1) {
                try { Thread.sleep(backoff); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); return -1; }
                backoff *= 2;
            }
        }
        log.error("[job={}] Device {} failed to delete after {} retries", jobId, deviceId, MAX_RETRIES);
        return -1;
    }

    private Map<String, String> buildUsernameMap(List<Employee> batch) {
        Map<String, String> map = new HashMap<>();
        for (Employee e : batch) {
            if (e.getUsername() != null) map.put(e.getUsername(), e.getId());
        }
        return map;
    }
}
