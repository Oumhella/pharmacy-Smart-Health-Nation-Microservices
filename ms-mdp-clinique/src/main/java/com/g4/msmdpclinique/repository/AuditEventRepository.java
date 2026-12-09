package com.g4.msmdpclinique.repository;

import com.g4.msmdpclinique.entity.AuditEvent;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;

public interface AuditEventRepository extends MongoRepository<AuditEvent, String> {

    long countByOutcomeAndActionIn(String outcome, Collection<String> actions);
}
