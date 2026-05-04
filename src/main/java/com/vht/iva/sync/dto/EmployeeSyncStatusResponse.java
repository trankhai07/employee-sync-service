package com.vht.iva.sync.dto;

import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class EmployeeSyncStatusResponse {

    private String deviceId;
    private int total;
    private int synced;
    private int failed;
    private int pending;
    private List<EmployeeStatus> employees;

    @Data
    public static class EmployeeStatus {
        private String employeeId;
        private String deviceId;
        private String maNV;
        private String username;
        private String fullName;
        private String department;
        private String status; // SUCCESS | FAILED | PENDING
        private String errorMessage;
        private Date lastModified;
    }
}
