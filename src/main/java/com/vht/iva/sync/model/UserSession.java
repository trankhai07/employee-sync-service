package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Document(collection = "UserSession")
public class UserSession {

    @Id
    private String id;

    private String userId;
    private String username;
    private String remoteAddress;
    private String userAgent;
    private Instant createDate;
    private Instant lastModified;
}
