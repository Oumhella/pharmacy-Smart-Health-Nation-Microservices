package com.g4.msmdpclinique.service;

import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * The last Topic B version applied per consultation (DPI_Reference.md §4.5, idempotence). A technical collection
 * like {@code counters}, not part of the data model: {@code _id} is the consultation id, {@code version} the
 * highest version stored, so the consultation document itself is untouched.
 */
@Component
public class TopicBOffsetStore {

    static final String COLLECTION = "topic_b_offsets";

    private final MongoOperations mongo;

    public TopicBOffsetStore(MongoOperations mongo) {
        this.mongo = mongo;
    }

    /** The highest version applied, or null when this consultation was never received on Topic B. */
    public Long lastVersion(String consultationId) {
        Document stored = mongo.findById(consultationId, Document.class, COLLECTION);
        return stored == null ? null : stored.get("version", Number.class).longValue();
    }

    /** Moves the version forward, never back. */
    public void advance(String consultationId, long version) {
        Query lower = Query.query(where("_id").is(consultationId).and("version").lt(version));
        try {
            mongo.upsert(lower, new Update().set("version", version), COLLECTION);
        } catch (DuplicateKeyException alreadyAtOrBeyond) {
            // the stored version is not lower: nothing to move
        }
    }
}
