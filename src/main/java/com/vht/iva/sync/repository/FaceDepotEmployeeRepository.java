package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.FaceDepotEmployee;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface FaceDepotEmployeeRepository extends MongoRepository<FaceDepotEmployee, String> {
    Optional<FaceDepotEmployee> findByDeviceIdAndEmployeeId(String deviceId, String employeeId);

    List<FaceDepotEmployee> findByDeviceIdAndEmployeeIdIn(String deviceId, List<String> employeeIds);

    List<FaceDepotEmployee> findByEmployeeIdIn(List<String> employeeIds);
}
