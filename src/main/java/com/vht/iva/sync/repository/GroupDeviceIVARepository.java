package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.GroupDeviceIVA;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface GroupDeviceIVARepository extends MongoRepository<GroupDeviceIVA, String> {
    Optional<GroupDeviceIVA> findByGroupIdAndDeviceId(String groupId, String deviceId);

    List<GroupDeviceIVA> findByGroupId(String groupId);

    List<GroupDeviceIVA> findByGroupIdIn(List<String> groupIds);
}
