package com.vht.iva.sync.dto;

import lombok.Data;

import java.util.Date;

@Data
public class SyncResponse {
    private String jobId;
    private String status;
    private Date createdAt;
}
