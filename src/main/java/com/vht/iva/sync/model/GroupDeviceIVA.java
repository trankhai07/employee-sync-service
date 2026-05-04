package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;

@Data
@Document(collection = "GroupDeviceIVA")
public class GroupDeviceIVA {

    @Id
    private String id;

    private boolean mqttServer;
    private boolean userViettelService;
    private boolean useEdgeStreamWs;
    private String camName;
    private String vmsClientId;
    private String addressEdge;
    private Date lastRecordFromEdge;
    private Integer recordEdgeStatus;
    private boolean isAvailableEdgeStream;
    private String deviceId;
    private String groupId;
    private String camAppAddr;
}
