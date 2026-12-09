package com.g4.mscertificationdmia.persistence;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Readable, unique numbers built from PostgreSQL sequences (V10):
 * CERT-IA-YYYY-NNN for certificates, DOS-CERT-YYYY-NNN for the reference returned to S3 (reference_s2).
 */
@Component
public class ReferenceGenerator {

    private final EntityManager em;
    private final Clock clock;

    public ReferenceGenerator(EntityManager em, Clock clock) {
        this.em = em;
        this.clock = clock;
    }

    public String nextCertificateNumber() {
        return "CERT-IA-%d-%03d".formatted(LocalDate.now(clock).getYear(), next("certificate_number_seq"));
    }

    public String nextSuspensionReference() {
        return "DOS-CERT-%d-%03d".formatted(LocalDate.now(clock).getYear(), next("suspension_reference_seq"));
    }

    private long next(String sequence) {
        return ((Number) em.createNativeQuery("select nextval('" + sequence + "')").getSingleResult()).longValue();
    }
}
