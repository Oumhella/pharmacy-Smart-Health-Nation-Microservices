package com.g4.macertsoc.securite;

/** Service dont un compte est référent (§12.2) : {@code { "groupe": "G1", "service": "ms-identite-ins" }}. */
public record ServiceReferent(String groupe, String service) {
}
