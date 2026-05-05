package com.vht.iva.sync.repository;

import com.vht.iva.sync.model.UserSession;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface UserSessionRepository extends MongoRepository<UserSession, String> {
}
