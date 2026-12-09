package com.g4.macertsoc.commun;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZoneOffset;

/**
 * Identifiants lisibles des ressources (ex. {@code INC-2026-0590}), tirés des séquences de la base (T2).
 * Une séquence ne revient jamais en arrière : un numéro n'est jamais réutilisé, même après une annulation.
 */
@Component
public class Identifiants {

    @PersistenceContext
    private EntityManager em;

    private final Clock horloge;

    public Identifiants(Clock horloge) {
        this.horloge = horloge;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String incident() {
        return String.format("INC-%d-%04d", annee(), suivant("incident_numero_seq"));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String evenement() {
        return String.format("EVT-%d-%05d", annee(), suivant("evenement_numero_seq"));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String recommandation() {
        return String.format("REC-%d-%04d", annee(), suivant("recommandation_numero_seq"));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String audit() {
        return String.format("AUD-%d-%04d", annee(), suivant("audit_m4_numero_seq"));
    }

    /** {@code PJ-0590-12} : partie numérique de l'incident, puis rang global de la pièce. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String pieceJointe(String numeroIncident) {
        String suffixe = numeroIncident.substring(numeroIncident.lastIndexOf('-') + 1);
        return "PJ-" + suffixe + "-" + suivant("piece_jointe_numero_seq");
    }

    private int annee() {
        return horloge.instant().atZone(ZoneOffset.UTC).getYear();
    }

    private long suivant(String sequence) {
        Object valeur = em.createNativeQuery("SELECT nextval('" + sequence + "')").getSingleResult();
        return ((Number) valeur).longValue();
    }
}
