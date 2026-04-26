package com.vht.iva.sync.service.handler;

import com.vht.iva.sync.model.DeviceIVA;
import com.vht.iva.sync.model.Employee;

import java.util.List;
import java.util.Map;

public interface DeviceHandler {

    /**
     * Sends a batch of employees to the device and updates sync status.
     *
     * @param device               target device
     * @param batch                list of employees (max 10)
     * @param usernameToEmployeeId map of username → employeeId for result mapping
     * @param jobId                current job ID for logging
     * @return true if the batch was accepted by the device
     */
    boolean handle(DeviceIVA device, List<Employee> batch,
                   Map<String, String> usernameToEmployeeId, String jobId);
}
