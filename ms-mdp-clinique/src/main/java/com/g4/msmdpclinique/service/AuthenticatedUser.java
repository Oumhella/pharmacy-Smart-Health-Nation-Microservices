package com.g4.msmdpclinique.service;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The caller of one request, read from the JWT only. Two keys that must not be confused:
 * {@link #auditIdentity()} is who the caller is in {@code AuditEvent.agent} ({@code uid}, else the token
 * subject for machines), {@link #inpe()} is which practitioner they are, for the doctor-match rules.
 * {@code ins} is the patient's own INS (G1's claim name, PATIENT accounts only).
 */
public record AuthenticatedUser(String type, String uid, String subject, String inpe, String ins,
                                String etablissement, List<String> matrixRoles, String network) {

    private static final Pattern INPE = Pattern.compile("INPE\\d{9}");

    public static AuthenticatedUser from(Jwt jwt, String network) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        List<String> matrixRoles = roles == null ? List.of()
                : roles.stream().filter(role -> role != null && !role.isBlank()).distinct().toList();
        String uid = claim(jwt, "uid");
        String inpe = claim(jwt, "inpe");

        boolean human = uid != null || (roles != null && !roles.isEmpty());
        return new AuthenticatedUser(human ? "human" : "system", uid,
                Objects.requireNonNullElse(jwt.getSubject(), "unknown"),
                inpe != null && INPE.matcher(inpe).matches() ? inpe : null,
                claim(jwt, "ins"), claim(jwt, "etablissement_actif"), matrixRoles, network);
    }

    private static String claim(Jwt jwt, String name) {
        String value = jwt.getClaimAsString(name);
        return value == null || value.isBlank() ? null : value;
    }

    /** The audit key and S3's forensic search key (DPI_Reference.md §2.3). */
    public String auditIdentity() {
        return uid != null ? uid : subject;
    }

    /** Never true for a caller without a valid {@code inpe}, nor for a consultation without one. */
    public boolean isPractitioner(String practitionerInpe) {
        return inpe != null && inpe.equals(practitionerInpe);
    }

    /** A {@code client_credentials} token of that client: no user claims at all. */
    public boolean isService(String clientId) {
        return "system".equals(type) && clientId.equals(subject);
    }

    /** For refusals, where no role granted anything. */
    public String firstRole() {
        return matrixRoles.isEmpty() ? null : matrixRoles.get(0);
    }
}
