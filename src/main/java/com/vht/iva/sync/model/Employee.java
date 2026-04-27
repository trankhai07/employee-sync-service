package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Document(collection = "Employee")
@CompoundIndex(name = "groupId_departmentId_id_idx", def = "{'groupId': 1, 'departmentId': 1, '_id': 1}")
public class Employee {

    @Id
    private String id;

    private String maNV;
    private String username;
    private String fullName;
    private String groupId;
    private String departmentId;
    private String email;
    private String faceFeatures;
    private String workingStatus;
    private String gender;
    private long timestamp;
    private Integer yearOfBirth;
    private String avatarFile;
}
