package com.vht.iva.sync.model;

import lombok.Data;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;

@Data
@Document(collection = "Group")
public class Group {

    @Id
    private String id;

    private String name;

    @Indexed
    private List<String> ancestorIds;
}
