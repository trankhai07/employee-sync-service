package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.GroupDeviceIVA;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface GroupDeviceIVARepository extends MongoRepository<GroupDeviceIVA, String> {
}
