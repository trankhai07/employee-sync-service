package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;

@Data
@Document(collection = "FaceDepotEmployee")
@CompoundIndex(name = "device_employee_idx", def = "{'deviceId': 1, 'employeeId': 1}", unique = true)
public class FaceDepotEmployee {

    @Id
    private String id;

    private String deviceId;
    private String employeeId;

    /**
     * null = not yet sent, true = success, false = failed
     */
    private Boolean sync;

    private String errorMessage;

    private Date createDate;
    private Date lastModified;
}
