package com.g4.macertsoc.integration.bouchons;

import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.integration.ClientRegistreIaS1;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Bouchon de développement/test pour S1 ({@code ms-ai-grc}), actif lorsque {@code MACERT_STUBS_ENABLED=true} (§17.2, T6).
 * Reprend le registre de démonstration de la maquette ({@code ui/src/data.ts}).
 */
@Component
@ConditionalOnProperty(name = "macert.stubs-enabled", havingValue = "true")
public class BouchonRegistreIaS1 implements ClientRegistreIaS1 {

    private static final Map<String, InfoIaS1> REGISTRE = Map.of(
            "RADIOSCAN", new InfoIaS1("RADIOSCAN", "RadioScan", "2.1", ClasseRisqueIa.ELEVE, "PUBLIEE"),
            "DERMASCAN", new InfoIaS1("DERMASCAN", "DermaScan", "1.4", ClasseRisqueIa.MOYEN, "PUBLIEE"),
            "IA-COMPLICATIONS", new InfoIaS1("IA-COMPLICATIONS", "Prédiction des complications", "0.9", ClasseRisqueIa.ELEVE, "PUBLIEE"),
            "MEDICAL-SCRIBE", new InfoIaS1("MEDICAL-SCRIBE", "Medical Scribe", "1.0", ClasseRisqueIa.MOYEN, "PUBLIEE"));

    @Override
    public Optional<InfoIaS1> lireIa(String iaId) {
        if (iaId == null || iaId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(REGISTRE.get(iaId.trim().toUpperCase()));
    }
}

