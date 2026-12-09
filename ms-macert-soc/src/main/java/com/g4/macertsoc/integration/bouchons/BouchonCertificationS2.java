package com.g4.macertsoc.integration.bouchons;

import com.g4.macertsoc.integration.ClientCertificationS2;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Year;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bouchon de développement/test pour S2 ({@code ms-certification-dm-ia}), actif lorsque {@code MACERT_STUBS_ENABLED=true}
 * (§10.2, §17.2, T6). Garantit l'idempotence sur {@code incidentId}.
 */
@Component
@ConditionalOnProperty(name = "macert.stubs-enabled", havingValue = "true")
public class BouchonCertificationS2 implements ClientCertificationS2 {

    private final Map<String, String> referencesParIncident = new ConcurrentHashMap<>(Map.of(
            "INC-2026-0590", "DOS-CERT-2026-077"));
    private final AtomicInteger sequence = new AtomicInteger(100);

    @Override
    public AccuseM2 envoyerIncident(DemandeM2 demande) {
        String ref = referencesParIncident.computeIfAbsent(
                demande.incidentId(),
                id -> String.format("DOS-CERT-%d-%03d", Year.now().getValue(), sequence.incrementAndGet()));
        return new AccuseM2(ref);
    }
}

