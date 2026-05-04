package com.vht.iva.sync.controller;

import com.vht.iva.sync.dto.JobStatusResponse;
import com.vht.iva.sync.dto.SyncRequest;
import com.vht.iva.sync.dto.SyncResponse;
import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.GroupDeviceIVA;
import com.vht.iva.sync.model.SyncJob;
import com.vht.iva.sync.repository.DeviceIVARepository;
import com.vht.iva.sync.repository.GroupDeviceIVARepository;
import com.vht.iva.sync.repository.SyncJobRepository;
import com.vht.iva.sync.service.DeleteOrchestrator;
import com.vht.iva.sync.service.GroupResolver;
import com.vht.iva.sync.service.SyncOrchestrator;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/sync/employee")
@RequiredArgsConstructor
public class SyncController {

    private final SyncOrchestrator syncOrchestrator;
    private final DeleteOrchestrator deleteOrchestrator;
    private final SyncJobRepository syncJobRepository;
    private final GroupDeviceIVARepository groupDeviceIVARepository;
    private final DeviceIVARepository deviceIVARepository;
    private final GroupResolver groupResolver;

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

    @PostMapping("/delete")
    public ResponseEntity<SyncResponse> triggerDelete(@RequestBody SyncRequest request) {
        SyncJob job = deleteOrchestrator.createJob(request.getGroupId(), request.getDepartmentId());
        deleteOrchestrator.runDelete(job.getId(), request.getGroupId(), request.getDepartmentId());

        SyncResponse response = new SyncResponse();
        response.setJobId(job.getId());
        response.setStatus(job.getStatus());
        response.setCreatedAt(job.getStartedAt());

        return ResponseEntity.accepted().body(response);
    }

    @GetMapping("/devices")
    public ResponseEntity<List<Map<String, String>>> getDevicesByGroup(@RequestParam String groupId) {
        List<String> allGroupIds = groupResolver.resolveWithDescendants(groupId);

        List<GroupDeviceIVA> groupDevices = groupDeviceIVARepository.findByGroupIdIn(allGroupIds);

        Map<String, DeviceIVA> deviceInfoMap = deviceIVARepository.findByGroupIdIn(allGroupIds)
                .stream()
                .collect(Collectors.toMap(DeviceIVA::getId, d -> d));

        List<Map<String, String>> result = groupDevices.stream()
                .filter(d -> d.getDeviceId() != null)
                .map(d -> {
                    Map<String, String> m = new HashMap<>();
                    m.put("deviceId", d.getDeviceId());
                    String camAppAddr = d.getCamAppAddr() != null ? d.getCamAppAddr() : "";
                    m.put("camAppAddr", camAppAddr);

                    DeviceIVA info = deviceInfoMap.get(d.getDeviceId());
                    String ip = (info != null && info.getIpDevice() != null) ? info.getIpDevice() : "";
                    String model = (info != null && info.getCamModel() != null) ? info.getCamModel() : "";
                    m.put("ipDevice", ip);
                    m.put("camModel", model);

                    // label priority: camName → ipDevice (– model) → camAppAddr → deviceId
                    String camName = d.getCamName() != null ? d.getCamName().strip() : "";
                    m.put("camName", camName);

                    String label;
                    if (!camName.isBlank()) {
                        label = camName;
                    } else if (!ip.isBlank() && !model.isBlank()) {
                        label = ip + " – " + model;
                    } else if (!ip.isBlank()) {
                        label = ip;
                    } else if (!camAppAddr.isBlank()) {
                        label = camAppAddr;
                    } else {
                        label = d.getDeviceId();
                    }
                    m.put("label", label);
                    return m;
                })
                .toList();
        return ResponseEntity.ok(result);
    }

    @GetMapping("/job/{jobId}")
    public ResponseEntity<JobStatusResponse> getJobStatus(@PathVariable String jobId) {
        return syncJobRepository.findById(jobId)
                .map(j -> {
                    JobStatusResponse resp = new JobStatusResponse();
                    resp.setJobId(j.getId());
                    resp.setStatus(j.getStatus());
                    resp.setDeviceIds(j.getDeviceIds());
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
