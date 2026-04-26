package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.SyncJob;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface SyncJobRepository extends MongoRepository<SyncJob, String> {
}
