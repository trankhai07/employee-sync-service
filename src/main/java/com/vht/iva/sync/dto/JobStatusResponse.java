package com.vht.iva.sync.dto;

import lombok.Data;

import java.util.Date;
import java.util.List;

@Data
public class JobStatusResponse {
    private String jobId;
    private String status;
    private List<String> deviceIds;
    private int totalDevices;
    private int totalEmployees;
    private int successCount;
    private int failedCount;
    private Date startedAt;
    private Date finishedAt;
}
