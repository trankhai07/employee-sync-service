package com.vht.iva.sync.controller;

import com.vht.iva.sync.dto.JobStatusResponse;
import com.vht.iva.sync.dto.SyncRequest;
import com.vht.iva.sync.dto.SyncResponse;
import com.vht.iva.sync.model.SyncJob;
import com.vht.iva.sync.repository.SyncJobRepository;
import com.vht.iva.sync.service.SyncOrchestrator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/sync/employee")
@RequiredArgsConstructor
public class SyncController {

    private final SyncOrchestrator syncOrchestrator;
    private final SyncJobRepository syncJobRepository;

    @PostMapping
    public ResponseEntity<SyncResponse> triggerSync(@RequestBody SyncRequest request) {
        SyncJob job = syncOrchestrator.createJob(request.getGroupId(), request.getDepartmentId());
        syncOrchestrator.runSync(job.getId(), request.getGroupId(), request.getDepartmentId());

        SyncResponse response = new SyncResponse();
        response.setJobId(job.getId());
        response.setStatus(job.getStatus());
        response.setCreatedAt(job.getStartedAt());

        return ResponseEntity.accepted().body(response);
    }

    @GetMapping("/job/{jobId}")
    public ResponseEntity<JobStatusResponse> getJobStatus(@PathVariable String jobId) {
        return syncJobRepository.findById(jobId)
                .map(j -> {
                    JobStatusResponse resp = new JobStatusResponse();
                    resp.setJobId(j.getId());
                    resp.setStatus(j.getStatus());
                    resp.setTotalDevices(j.getTotalDevices());
                    resp.setTotalEmployees(j.getTotalEmployees());
                    resp.setSuccessCount(j.getSuccessCount());
                    resp.setFailedCount(j.getFailedCount());
                    resp.setStartedAt(j.getStartedAt());
                    resp.setFinishedAt(j.getFinishedAt());
                    return ResponseEntity.ok(resp);
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
