package com.g4.macertsoc.admin;

import com.g4.macertsoc.persistance.depot.ReferentDepot;
import com.g4.macertsoc.securite.AnnuaireReferents;
import com.g4.macertsoc.securite.ServiceReferent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Annuaire des référents adossé à la table {@code referent} (D8, T28) : lu à chaque requête d'un compte
 * pour lui donner l'autorité {@code REFERENT} et son périmètre (ses services).
 */
@Component
public class AnnuaireReferentsBase implements AnnuaireReferents {

    private final ReferentDepot depot;

    public AnnuaireReferentsBase(ReferentDepot depot) {
        this.depot = depot;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ServiceReferent> servicesDe(String uid) {
        if (uid == null || uid.isBlank()) {
            return List.of();
        }
        return depot.findByUid(uid.trim()).stream()
                .map(r -> new ServiceReferent(r.getGroupe().name(), r.getService()))
                .distinct()
                .toList();
    }
}
