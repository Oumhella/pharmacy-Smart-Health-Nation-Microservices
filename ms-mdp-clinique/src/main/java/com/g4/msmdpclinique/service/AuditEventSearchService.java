package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.fhir.search.DateRangeFilter;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Forensic AuditEvent search (S3 M4 query) with _count pagination. */
@Service
public class AuditEventSearchService {

    public static final int DEFAULT_COUNT = 50;
    public static final int MAX_COUNT = 200;

    private final MongoOperations mongo;

    public AuditEventSearchService(MongoOperations mongo) {
        this.mongo = mongo;
    }

    public Page search(String agentIdentity, List<String> dateParams, Integer count, Integer page) {
        DateRangeFilter range = DateRangeFilter.parse(dateParams);
        List<Criteria> criteria = new ArrayList<>();

        if (agentIdentity != null && !agentIdentity.isBlank()) {
            criteria.add(Criteria.where("agent.identity").is(agentIdentity.trim()));
        }
        if (range.fromInclusive() != null) {
            criteria.add(Criteria.where("recorded").gte(range.fromInclusive()));
        }
        if (range.fromExclusive() != null) {
            criteria.add(Criteria.where("recorded").gt(range.fromExclusive()));
        }
        if (range.toInclusive() != null) {
            criteria.add(Criteria.where("recorded").lte(range.toInclusive()));
        }
        if (range.toExclusive() != null) {
            criteria.add(Criteria.where("recorded").lt(range.toExclusive()));
        }

        int pageSize = count == null ? DEFAULT_COUNT : Math.max(1, Math.min(count, MAX_COUNT));
        int pageIndex = page == null ? 0 : Math.max(0, page);

        Query countQuery = new Query();
        if (!criteria.isEmpty()) {
            countQuery.addCriteria(new Criteria().andOperator(criteria));
        }
        long total = mongo.count(countQuery, AuditEvent.class);

        Query query = new Query();
        if (!criteria.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(criteria));
        }
        query.with(Sort.by(Sort.Direction.DESC, "recorded"));
        query.skip((long) pageIndex * pageSize).limit(pageSize);

        List<AuditEvent> items = mongo.find(query, AuditEvent.class);
        boolean hasNext = ((long) (pageIndex + 1) * pageSize) < total;
        return new Page(items, (int) total, pageSize, pageIndex, hasNext);
    }

    public record Page(List<AuditEvent> items, int total, int count, int page, boolean hasNext) {
    }
}
