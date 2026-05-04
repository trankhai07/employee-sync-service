package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.List;
import java.util.Map;

@Data
@Document(collection = "Employee")
@CompoundIndex(name = "groupId_department_id_idx", def = "{'groupId': 1, 'department': 1, '_id': 1}")
public class Employee {

    @Id
    private String id;

    @Field("msnv")
    private String maNV;

    private String nationalId;
    private String fullName;
    private String username;
    private String email;
    private String phone;
    private String position;
    private String groupId;

    @Field("department")
    private String departmentId;

    private String workingStatus;
    private String status;
    private String yearOfBirth;
    private String avatarFile;
    private List<Map<String, Object>> faceFeatures;
    private long timestamp;
    private long createDate;
    private long lastModified;
    private boolean vip;
    private boolean auto;
    private String plateLabel;
    private String gender;
    private int hasWorking;
    private int alertCategory;
    private boolean headOfDepartment;
    private boolean activeLoginApp;
}
