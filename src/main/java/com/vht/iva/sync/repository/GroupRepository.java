package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.Group;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface GroupRepository extends MongoRepository<Group, String> {

    List<Group> findByAncestorIdsContaining(String ancestorId);
}
