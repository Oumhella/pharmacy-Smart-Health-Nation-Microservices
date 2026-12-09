package com.g4.macertsoc.integration.bouchons;

import com.g4.macertsoc.integration.ClientAuditS4;
import com.g4.macertsoc.persistance.AccesM4;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Bouchon de développement/test pour S4 ({@code ms-mdp-clinique}), actif lorsque {@code MACERT_STUBS_ENABLED=true}
 * (§10.3, §17.2, T6). Produit des accès synthétiques sans aucune donnée de santé ni identité de patient.
 */
@Component
@ConditionalOnProperty(name = "macert.stubs-enabled", havingValue = "true")
public class BouchonAuditS4 implements ClientAuditS4 {

    @Override
    public List<AccesM4> rechercherAcces(String compteUid, Instant debut, Instant fin) {
        List<AccesM4> resultats = new ArrayList<>();
        int total = "1042".equals(compteUid) ? 20 : 5;
        Instant curseur = debut;
        for (int i = 0; i < total; i++) {
            Instant dateAcces = curseur.plus(i * 12L, ChronoUnit.SECONDS);
            if (dateAcces.isAfter(fin)) {
                break;
            }
            String action = (i % 7 == 0) ? "U" : "R";
            String dossierRef = String.format("Patient/REF-%04X", 0xA91F + i * 37);
            String etablissement = (i % 5 == 4) ? "CHU_FES" : "CHU_TETOUAN";
            resultats.add(new AccesM4(dateAcces, action, dossierRef, etablissement, "185.xx.xx.12"));
        }
        return List.copyOf(resultats);
    }
}

