package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.web.dto.StatsResponse;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * The service's operational numbers for G3's supervision Hub. A {@code code} keeps the same meaning
 * for good: to change a definition, add a new code.
 */
@Service
public class StatsService {

    private static final String SOURCE = "dpi";

    private final ConsultationRepository consultations;
    private final AuditEventRepository audits;
    private final MongoOperations mongo;

    public StatsService(ConsultationRepository consultations, AuditEventRepository audits, MongoOperations mongo) {
        this.consultations = consultations;
        this.audits = audits;
        this.mongo = mongo;
    }

    public StatsResponse snapshot() {
        return new StatsResponse(SOURCE, Instant.now().truncatedTo(ChronoUnit.SECONDS), List.of(
                element("consultations_total", "Consultations enregistrées", consultations.count()),
                element("documents_crees_total", "Documents créés", attachedDocuments()),
                // Writes only: refused reads and downloads are audited too, but are not écritures.
                element("ecritures_refusees", "Écritures refusées", audits.countByOutcomeAndActionIn(
                        AuditEventService.OUTCOME_REFUSED,
                        List.of(AuditEventService.ACTION_CREATE, AuditEventService.ACTION_UPDATE)))));
    }

    /** Entries of {@code attached_documents[]} across all consultations, counted by the database. */
    private long attachedDocuments() {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.unwind("attached_documents"),
                Aggregation.count().as("total"));
        Document result = mongo
                .aggregate(aggregation, mongo.getCollectionName(Consultation.class), Document.class)
                .getUniqueMappedResult();
        // No document at all means no group, hence no result.
        return result == null ? 0 : result.get("total", Number.class).longValue();
    }

    private static StatsResponse.Element element(String code, String libelle, long valeur) {
        return new StatsResponse.Element(code, libelle, new StatsResponse.Donnees(valeur));
    }
}
