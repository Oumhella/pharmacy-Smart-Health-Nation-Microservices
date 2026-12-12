package com.g3.msrecherche.service;

import com.g3.msrecherche.config.RechercheProperties;
import org.springframework.stereotype.Component;

/** Masque les effectifs agrégés inférieurs au seuil de confidentialité configuré. */
@Component
public class ConfidentialityPolicy {

    private final int seuil;

    public ConfidentialityPolicy(RechercheProperties properties) {
        this(properties.confidentialite().seuilEffectif());
    }

    ConfidentialityPolicy(int seuil) {
        if (seuil < 1) {
            throw new IllegalArgumentException("Le seuil de confidentialité doit être positif.");
        }
        this.seuil = seuil;
    }

    public Long maskCount(Long count) {
        if (count == null) return null;
        if (count < 0) throw new IllegalArgumentException("Un effectif ne peut pas être négatif.");
        return count < seuil ? null : count;
    }

    public Long maskCount(long count) {
        return maskCount(Long.valueOf(count));
    }
}
