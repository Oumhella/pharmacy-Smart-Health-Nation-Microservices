package com.g4.macertsoc.integration.bouchons;

import com.g4.macertsoc.integration.ClientComptesG1;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Bouchon des comptes G1 (D23), actif avec {@code MACERT_STUBS_ENABLED=true} : mêmes comptes que la maquette.
 */
@Component
@ConditionalOnProperty(name = "macert.stubs-enabled", havingValue = "true")
public class BouchonComptesG1 implements ClientComptesG1 {

    private static final Map<String, CompteG1> COMPTES = Map.of(
            "2210", new CompteG1("2210", "ACTIF", Set.of("ANALYSTE_CERT"), "Salma Benali"),
            "2215", new CompteG1("2215", "ACTIF", Set.of("ANALYSTE_CERT"), "Omar Chraibi"),
            "2218", new CompteG1("2218", "INACTIF", Set.of("ANALYSTE_CERT"), "Analyste désactivé"),
            "1187", new CompteG1("1187", "ACTIF", Set.of("DECLARANT_HOPITAL"), "Youssef Idrissi"),
            "1190", new CompteG1("1190", "ACTIF", Set.of("DECLARANT_HOPITAL"), "Nadia Amrani"),
            "2047", new CompteG1("2047", "ACTIF", Set.of("AGENT_AGENCE"), "Karim Alaoui"),
            "3120", new CompteG1("3120", "ACTIF", Set.of("ADMIN_PHARMACIE"), "Leila Tazi"),
            "1001", new CompteG1("1001", "ACTIF", Set.of("SUPER_ADMIN"), "Nora El Mansouri"));

    @Override
    public Optional<CompteG1> lireCompte(String uid) {
        return Optional.ofNullable(uid == null ? null : COMPTES.get(uid.trim()));
    }

    @Override
    public Optional<CompteG1> lireCompte(String uid, String role) {
        return lireCompte(uid).filter(c -> role == null || c.aLeRole(role));
    }

    @Override
    public List<CompteG1> listerAnalystes() {
        return COMPTES.values().stream()
                .filter(c -> c.aLeRole("ANALYSTE_CERT") && c.estActif())
                .sorted((a, b) -> a.uid().compareTo(b.uid()))
                .toList();
    }
}
