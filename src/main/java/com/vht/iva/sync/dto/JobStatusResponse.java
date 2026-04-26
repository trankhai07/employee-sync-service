package com.vht.iva.sync.dto;

import lombok.Data;

import java.util.Date;

@Data
public class JobStatusResponse {
    private String jobId;
    private String status;
    private int totalDevices;
    private int totalEmployees;
    private int successCount;
    private int failedCount;
    private Date startedAt;
    private Date finishedAt;
}
