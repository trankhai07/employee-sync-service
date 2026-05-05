package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.util.List;

@Data
@Document(collection = "User")
public class User {

    @Id
    private String id;

    private String username;

    /** Format: "iterations:salt_hex:hash_hex" (PBKDF2-HMAC-SHA1) */
    private String password;

    private String sessionId;
    private String groupId;

    @Field("groupAncestorIds")
    private List<String> groupAncestorIds;
}
