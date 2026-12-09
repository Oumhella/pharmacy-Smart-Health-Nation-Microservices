package com.g4.macertsoc.integration;

import com.g4.macertsoc.persistance.AccesM4;

import java.time.Instant;
import java.util.List;

/**
 * Enquête d'accès M4 de S3 vers S4 ({@code ms-mdp-clinique}, §9.4, §10.3, T6, T22).
 */
public interface ClientAuditS4 {

    List<AccesM4> rechercherAcces(String compteUid, Instant debut, Instant fin);
}

