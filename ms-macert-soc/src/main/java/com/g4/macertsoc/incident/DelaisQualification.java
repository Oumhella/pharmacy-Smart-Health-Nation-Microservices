package com.g4.macertsoc.incident;

import com.g4.macertsoc.config.MacertProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Délai de qualification (§3.1 F4, §9.2) : 4 h, ou 30 min pour un incident CRITIQUE, à compter de la
 * déclaration ou de la première alerte. Valeurs réglables par MACERT_DELAI_QUALIFICATION(_CRITIQUE).
 */
@Component
public class DelaisQualification {

    private final MacertProperties proprietes;

    public DelaisQualification(MacertProperties proprietes) {
        this.proprietes = proprietes;
    }

    public Duration delai(Gravite gravite) {
        return gravite == Gravite.CRITIQUE ? proprietes.delaiQualificationCritique() : proprietes.delaiQualification();
    }

    public Instant echeance(Gravite gravite, Instant dateDeclaration) {
        return dateDeclaration.plus(delai(gravite));
    }

    /** F5 : incident encore DECLARE après son échéance. */
    public boolean estEnRetard(StatutIncident statut, Instant echeance, Instant maintenant) {
        return statut == StatutIncident.DECLARE && maintenant.isAfter(echeance);
    }
}
