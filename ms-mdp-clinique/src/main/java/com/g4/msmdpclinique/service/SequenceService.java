package com.g4.msmdpclinique.service;

import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/** Readable string ids ({@code cons-043}) from an atomic per-collection counter. */
@Service
public class SequenceService {

    static final String COUNTERS = "counters";

    private final MongoOperations mongo;

    public SequenceService(MongoOperations mongo) {
        this.mongo = mongo;
    }

    public String nextId(String collection, String prefix) {
        return nextId(collection, prefix, () -> mongo.getCollection(collection).find()
                .projection(new Document("_id", 1))
                .map(document -> String.valueOf(document.get("_id")))
                .into(new ArrayList<>()));
    }

    /**
     * For ids that are not a collection's {@code _id} (prescriptions, embedded in consultations):
     * {@code storedIds} is only read when the counter does not exist yet.
     */
    public String nextId(String counterName, String prefix, Supplier<? extends Collection<String>> storedIds) {
        Query counter = Query.query(where("_id").is(counterName));
        if (!mongo.exists(counter, COUNTERS)) {
            initialise(counter, prefix, storedIds.get());
        }
        Document updated = mongo.findAndModify(counter, new Update().inc("seq", 1L),
                FindAndModifyOptions.options().returnNew(true), Document.class, COUNTERS);
        return "%s-%03d".formatted(prefix, updated.get("seq", Number.class).longValue());
    }

    /** Starts after the highest id already stored, so seeded documents are never reused. */
    private void initialise(Query counter, String prefix, Collection<String> storedIds) {
        Pattern id = Pattern.compile(Pattern.quote(prefix) + "-(\\d{1,18})");
        long highest = 0;
        for (String stored : storedIds) {
            Matcher matcher = id.matcher(String.valueOf(stored));
            if (matcher.matches()) {
                highest = Math.max(highest, Long.parseLong(matcher.group(1)));
            }
        }
        try {
            mongo.upsert(counter, new Update().setOnInsert("seq", highest), COUNTERS);
        } catch (DuplicateKeyException alreadyCreatedByAnotherRequest) {
            // the counter exists, which is all we need
        }
    }
}
