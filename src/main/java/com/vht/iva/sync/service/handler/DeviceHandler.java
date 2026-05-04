package com.vht.iva.sync.service.handler;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;
import com.vht.iva.sync.model.GroupDeviceIVA;

import java.util.List;
import java.util.Map;

public interface DeviceHandler {

    // Returns number of employees successfully synced; -1 means fatal error (trigger retry)
    int handle(DeviceIVA device, GroupDeviceIVA group, List<Employee> batch,
               Map<String, String> usernameToEmployeeId, String jobId);
}