package com.vht.iva.sync.service;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.repository.GroupDeviceIVARepository;
import com.vht.iva.sync.service.handler.DeviceHandler;
import com.vht.iva.sync.service.handler.HttpDeviceHandler;
import com.vht.iva.sync.service.handler.MqttDeviceHandler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceSyncWorker {

    private final GroupDeviceIVARepository groupDeviceIVARepository;
    private final EmployeePageReader pageReader;
    private final HttpDeviceHandler httpDeviceHandler;
    private final MqttDeviceHandler mqttDeviceHandler;
    private final ResultApplier resultApplier;

    private static final int MAX_RETRIES = 5;
    private static final long INITIAL_BACKOFF_MS = 2_000L;

    public record WorkerResult(int success, int failed) {}

    public WorkerResult process(DeviceIVA device, String groupId, String departmentId, String jobId) {
        GroupDeviceIVA group = groupDeviceIVARepository.findById(device.getId()).orElse(null);
        if (group == null) {
            log.warn("[job={}] GroupDeviceIVA not found for device {}", jobId, device.getId());
            return new WorkerResult(0, 0);
        }

        DeviceHandler handler = group.isMqttServer() ? mqttDeviceHandler : httpDeviceHandler;
        log.info("[job={}] Device {} using {} protocol", jobId, device.getId(),
                group.isMqttServer() ? "MQTT" : "HTTP");

        int success = 0;
        int failed = 0;
        String lastId = null;

        while (true) {
            List<Employee> batch = pageReader.nextPage(groupId, departmentId, lastId);
            if (batch.isEmpty()) break;

            Map<String, String> usernameToEmployeeId = buildUsernameMap(batch);

            boolean batchSuccess = executeWithRetry(
                    () -> handler.handle(device, group, batch, usernameToEmployeeId, jobId),
                    device.getId(), jobId);

            if (batchSuccess) {
                success += batch.size();
            } else {
                resultApplier.markAllFailed(device.getId(), usernameToEmployeeId);
                failed += batch.size();
            }

            lastId = batch.get(batch.size() - 1).getId();
        }

        log.info("[job={}] Device {} done — success={}, failed={}", jobId, device.getId(), success, failed);
        return new WorkerResult(success, failed);
    }

    private boolean executeWithRetry(Supplier<Boolean> action, String deviceId, String jobId) {
        long backoff = INITIAL_BACKOFF_MS;
        for (int attempt = 0; attempt < MAX_RETRIES; attempt++) {
            try {
                if (Boolean.TRUE.equals(action.get())) return true;
            } catch (Exception e) {
                log.warn("[job={}] Device {} retry {}/{}: {}", jobId, deviceId, attempt + 1, MAX_RETRIES, e.getMessage());
            }
            if (attempt < MAX_RETRIES - 1) {
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return false;
                }
                backoff *= 2; // 2s → 4s → 8s → 16s → 32s
            }
        }
        log.error("[job={}] Device {} failed after {} retries", jobId, deviceId, MAX_RETRIES);
        return false;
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
