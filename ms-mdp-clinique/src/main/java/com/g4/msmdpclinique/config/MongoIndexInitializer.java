package com.g4.msmdpclinique.config;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.PartialIndexFilter;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

/** The indexes of conventions.md §1, kept in one place. Runs before the seed. */
@Component
@Order(1)
public class MongoIndexInitializer implements ApplicationRunner {

    private final MongoTemplate mongo;

    public MongoIndexInitializer(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongo.indexOps(Patient.class).ensureIndex(new Index().on("ins", Direction.ASC).unique());
        mongo.indexOps(Consultation.class).ensureIndex(new Index().on("patient_id", Direction.ASC));
        mongo.indexOps(Consultation.class).ensureIndex(new Index().on("doctor.inpe", Direction.ASC));
        // Topic C (conventions.md §6): find the prescription, and never store one dispensation twice.
        mongo.indexOps(Consultation.class).ensureIndex(new Index().on("prescriptions.id", Direction.ASC));
        mongo.indexOps(Consultation.class).ensureIndex(new Index()
                .on("prescriptions.dispensations.identifier", Direction.ASC)
                .unique()
                .partial(PartialIndexFilter.of(Criteria.where("prescriptions.dispensations.identifier").exists(true))));
        mongo.indexOps(AuditEvent.class).ensureIndex(
                new Index().on("agent.identity", Direction.ASC).on("recorded", Direction.DESC));
        mongo.indexOps(AuditEvent.class).ensureIndex(
                new Index().on("entity.patient_id", Direction.ASC).on("recorded", Direction.DESC));
        // The abnormal-access scan (S3 alerts) reads every recent event, whoever the account.
        mongo.indexOps(AuditEvent.class).ensureIndex(new Index().on("recorded", Direction.DESC));
    }
}
