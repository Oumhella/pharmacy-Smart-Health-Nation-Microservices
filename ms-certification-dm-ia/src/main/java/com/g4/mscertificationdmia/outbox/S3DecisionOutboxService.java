package com.g4.mscertificationdmia.outbox;

import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.S3Decision;
import com.g4.mscertificationdmia.domain.S3DecisionOutbox;
import com.g4.mscertificationdmia.domain.SuspensionCase;
import com.g4.mscertificationdmia.persistence.S3DecisionOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Queues a decision for S3 in the SAME transaction as the business change (MANDATORY), so a committed decision is
 * always delivered and an aborted one never is. Body = S3 contract v2.3 §10.5, Idempotency-Key =
 * {reference_s2}-{decision} so every retry is recognized by S3.
 */
@Service
public class S3DecisionOutboxService {

    private final S3DecisionOutboxRepository outbox;

    public S3DecisionOutboxService(S3DecisionOutboxRepository outbox) {
        this.outbox = outbox;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(SuspensionCase suspensionCase, RegistryEntry entry, S3Decision decision, String comment,
                        Instant decidedAt) {
        String key = suspensionCase.getReferenceS2() + "-" + decision.name();
        if (outbox.existsByIdempotencyKey(key)) return;      // the same decision is never queued twice

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reference_s2", suspensionCase.getReferenceS2());
        payload.put("ia_id", suspensionCase.getAiId());
        payload.put("certificat_id", entry.getCertificateNumber());
        payload.put("decision", decision.name());
        payload.put("date_decision", decidedAt.toString());
        payload.put("commentaire", comment);
        outbox.save(S3DecisionOutbox.pending(suspensionCase.getId(), suspensionCase.getIncidentId(), decision,
                payload, key));
    }
}
