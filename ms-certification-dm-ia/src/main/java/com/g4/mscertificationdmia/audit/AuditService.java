package com.g4.mscertificationdmia.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.g4.mscertificationdmia.api.CorrelationIdFilter;
import com.g4.mscertificationdmia.security.CurrentUser;
import jakarta.persistence.EntityManager;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeSet;

/**
 * The only way to write the audit journal. Must be called inside the business transaction
 * (MANDATORY), so an event exists if and only if the change it describes was committed.
 *
 * Never put tokens, API keys, document contents or test-set data in `details`.
 * Use simple values (strings, numbers, booleans): convert UUIDs with toString().
 */
@Service
public class AuditService {

    public static final String SYSTEM_ACTOR = "system";
    private static final long CHAIN_LOCK_KEY = 4_200_001L;

    private final AuditEventRepository repository;
    private final EntityManager em;
    private final ObjectMapper canonicalMapper;
    private final boolean hashChain;

    public AuditService(AuditEventRepository repository, EntityManager em, ObjectMapper mapper,
                        @Value("${s2.audit.hash-chain:false}") boolean hashChain) {
        this.repository = repository;
        this.em = em;
        this.canonicalMapper = mapper.copy().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
        this.hashChain = hashChain;
    }

    /** Record an action by the authenticated caller. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditAction action, String entityType, Object entityId, Map<String, Object> details) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            recordAs(SYSTEM_ACTOR, "SYSTEM", action, entityType, entityId, details);
            return;
        }
        CurrentUser user = CurrentUser.from(auth);
        recordAs(user.uid(), String.join(",", new TreeSet<>(user.roles())), action, entityType, entityId, details);
    }

    /** Record an action by a background job (no user token). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSystem(AuditAction action, String entityType, Object entityId, Map<String, Object> details) {
        recordAs(SYSTEM_ACTOR, "SYSTEM", action, entityType, entityId, details);
    }

    private void recordAs(String actorUid, String actorRoles, AuditAction action, String entityType,
                          Object entityId, Map<String, Object> details) {
        // microsecond precision = what timestamptz stores, so a later hash check matches
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        var event = new AuditEvent(now, actorUid, actorRoles, action.name(), entityType,
                entityId == null ? null : String.valueOf(entityId),
                details == null || details.isEmpty() ? null : details,
                MDC.get(CorrelationIdFilter.MDC_KEY));

        if (hashChain) {
            // serialize writers until this transaction commits, so the chain has no fork
            em.createNativeQuery("SELECT CAST(pg_advisory_xact_lock(:k) AS text)")
                    .setParameter("k", CHAIN_LOCK_KEY).getResultList();
            String prev = repository.findFirstByOrderByIdDesc().map(AuditEvent::getHash).orElse("");
            event.chain(prev.isEmpty() ? null : prev, sha256(prev + "|" + canonical(event)));
        }
        repository.save(event);
    }

    private String canonical(AuditEvent e) {
        try {
            return String.join("|",
                    e.getOccurredAt().toString(), nz(e.getActorUid()), nz(e.getActorRoles()), e.getAction(),
                    e.getEntityType(), nz(e.getEntityId()), nz(e.getCorrelationId()),
                    e.getDetails() == null ? "" : canonicalMapper.writeValueAsString(e.getDetails()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize audit details", ex);
        }
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
