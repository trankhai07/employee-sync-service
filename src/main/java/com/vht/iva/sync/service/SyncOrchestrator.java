package com.vht.iva.sync.service;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.SyncJob;
import com.vht.iva.sync.repository.DeviceIVARepository;
import com.vht.iva.sync.repository.SyncJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SyncOrchestrator {

    private final DeviceIVARepository deviceIVARepository;
    private final SyncJobRepository syncJobRepository;
    private final DeviceSyncWorker deviceSyncWorker;
    private final GroupResolver groupResolver;

    private static final int MAX_CONCURRENT_DEVICES = 5;

    public SyncJob createJob(String groupId, String departmentId) {
        SyncJob job = new SyncJob();
        job.setId(UUID.randomUUID().toString());
        job.setGroupId(groupId);
        job.setDepartmentId(departmentId);
        job.setStatus("ACCEPTED");
        job.setStartedAt(new Date());
        return syncJobRepository.save(job);
    }

    @Async("taskExecutor")
    public void runSync(String jobId, String groupId, String departmentId) {
        SyncJob job = syncJobRepository.findById(jobId).orElseThrow();
        job.setStatus("IN_PROGRESS");
        syncJobRepository.save(job);

        List<String> allGroupIds = groupResolver.resolveWithDescendants(groupId);
        List<DeviceIVA> devices = deviceIVARepository.findByGroupIdIn(allGroupIds);
        job.setTotalDevices(devices.size());
        job.setDeviceIds(devices.stream().map(DeviceIVA::getId).toList());
        syncJobRepository.save(job);

        log.info("[job={}] Starting sync — {} devices across {} groups, rootGroupId={}",
                jobId, devices.size(), allGroupIds.size(), groupId);

        Semaphore semaphore = new Semaphore(MAX_CONCURRENT_DEVICES);
        ExecutorService executor = Executors.newFixedThreadPool(MAX_CONCURRENT_DEVICES);

        List<CompletableFuture<DeviceSyncWorker.WorkerResult>> futures = devices.stream()
                .map(device -> CompletableFuture.supplyAsync(() -> {
                    try {
                        semaphore.acquire();
                        return deviceSyncWorker.process(device, allGroupIds, departmentId, jobId);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        log.error("[job={}] Interrupted while waiting for semaphore", jobId);
                        return new DeviceSyncWorker.WorkerResult(0, 0);
                    } finally {
                        semaphore.release();
                    }
                }, executor))
                .toList();

        int totalSuccess = 0;
        int totalFailed = 0;

        for (CompletableFuture<DeviceSyncWorker.WorkerResult> future : futures) {
            try {
                DeviceSyncWorker.WorkerResult result = future.get();
                totalSuccess += result.success();
                totalFailed += result.failed();
            } catch (InterruptedException | ExecutionException e) {
                log.error("[job={}] Device future error: {}", jobId, e.getMessage());
                totalFailed++;
            }
        }

        executor.shutdown();

        job.setSuccessCount(totalSuccess);
        job.setFailedCount(totalFailed);
        job.setTotalEmployees(totalSuccess + totalFailed);
        job.setStatus(totalFailed == 0 ? "COMPLETED" : "FAILED");
        job.setFinishedAt(new Date());
        syncJobRepository.save(job);

        log.info("[job={}] Finished — success={}, failed={}", jobId, totalSuccess, totalFailed);
    }
}
