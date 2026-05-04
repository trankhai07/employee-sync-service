package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;
import java.util.List;

@Data
@Document(collection = "SyncJob")
public class SyncJob {

    @Id
    private String id;

    private String type;   // SYNC | DELETE
    private String status; // ACCEPTED | IN_PROGRESS | COMPLETED | FAILED
    private String groupId;
    private String departmentId;
    private List<String> deviceIds;
    private int totalDevices;
    private int totalEmployees;
    private int successCount;
    private int failedCount;
    private Date startedAt;
    private Date finishedAt;
}
