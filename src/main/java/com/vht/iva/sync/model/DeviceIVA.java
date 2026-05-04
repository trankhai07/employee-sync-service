package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.List;

@Data
@Document(collection = "DeviceIVA")
public class DeviceIVA {

    @Id
    @Field("_id")
    private String id;

    private String orgId;
    private String groupId;
    private List<String> groupAccessorIds;
    private String camModel;
    private String camUsername;
    private String camPassword;
    private String verificationCode;
    private String ipDevice;
}
