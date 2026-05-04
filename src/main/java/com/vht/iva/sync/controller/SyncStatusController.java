package com.vht.iva.sync.controller;

import com.vht.iva.sync.dto.EmployeeSyncStatusResponse;
import com.vht.iva.sync.dto.EmployeeSyncStatusResponse.EmployeeStatus;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.FaceDepotEmployee;
import com.vht.iva.sync.repository.FaceDepotEmployeeRepository;
import com.vht.iva.sync.service.EmployeePageReader;
import com.vht.iva.sync.service.GroupResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/sync/status")
@RequiredArgsConstructor
public class SyncStatusController {

    private final EmployeePageReader pageReader;
    private final FaceDepotEmployeeRepository faceDepotEmployeeRepository;
    private final GroupResolver groupResolver;

    @GetMapping
    public ResponseEntity<EmployeeSyncStatusResponse> getStatus(
            @RequestParam String groupId,
            @RequestParam(required = false) String departmentId,
            @RequestParam(required = false) String deviceId) {

        List<String> allGroupIds = groupResolver.resolveWithDescendants(groupId);

        // Collect all employees from root group + all descendant groups
        List<Employee> employees = new ArrayList<>();
        String lastId = null;
        while (true) {
            List<Employee> page = pageReader.nextPage(allGroupIds, departmentId, lastId);
            if (page.isEmpty()) break;
            employees.addAll(page);
            lastId = page.get(page.size() - 1).getId();
        }

        List<String> employeeIds = employees.stream().map(Employee::getId).toList();

        List<FaceDepotEmployee> faceRecords = (deviceId != null && !deviceId.isBlank())
                ? faceDepotEmployeeRepository.findByDeviceIdAndEmployeeIdIn(deviceId, employeeIds)
                : faceDepotEmployeeRepository.findByEmployeeIdIn(employeeIds);

        // When multiple records exist per employee (multiple devices), keep the best:
        // sync=true > sync=false > sync=null
        Map<String, FaceDepotEmployee> syncMap = new HashMap<>();
        for (FaceDepotEmployee f : faceRecords) {
            syncMap.merge(f.getEmployeeId(), f, (existing, candidate) -> {
                if (Boolean.TRUE.equals(existing.getSync())) return existing;
                if (Boolean.TRUE.equals(candidate.getSync())) return candidate;
                if (Boolean.FALSE.equals(existing.getSync())) return existing;
                return candidate;
            });
        }

        List<EmployeeStatus> statuses = new ArrayList<>();
        int synced = 0, failed = 0, pending = 0;

        for (Employee emp : employees) {
            FaceDepotEmployee face = syncMap.get(emp.getId());

            EmployeeStatus s = new EmployeeStatus();
            s.setEmployeeId(emp.getId());
            s.setMaNV(emp.getMaNV());
            s.setUsername(emp.getUsername());
            s.setFullName(emp.getFullName());
            s.setDepartment(emp.getDepartmentId());

            if (face == null || face.getSync() == null) {
                s.setStatus("PENDING");
                pending++;
            } else if (Boolean.TRUE.equals(face.getSync())) {
                s.setStatus("SUCCESS");
                synced++;
            } else {
                s.setStatus("FAILED");
                s.setErrorMessage(face.getErrorMessage());
                failed++;
            }

            if (face != null) {
                s.setDeviceId(face.getDeviceId());
                s.setLastModified(face.getLastModified());
            }
            statuses.add(s);
        }

        EmployeeSyncStatusResponse response = new EmployeeSyncStatusResponse();
        response.setDeviceId(deviceId);
        response.setTotal(employees.size());
        response.setSynced(synced);
        response.setFailed(failed);
        response.setPending(pending);
        response.setEmployees(statuses);

        return ResponseEntity.ok(response);
    }
}