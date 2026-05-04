package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.DeviceIVA;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface DeviceIVARepository extends MongoRepository<DeviceIVA, String> {
    List<DeviceIVA> findByGroupId(String groupId);

    List<DeviceIVA> findByGroupIdIn(List<String> groupIds);
}
