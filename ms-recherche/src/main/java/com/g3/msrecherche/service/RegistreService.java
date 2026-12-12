package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.CohortStatsResponse;
import com.g3.msrecherche.dto.RegistryResponse;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.EntrepotOmopRepository;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Consultation agrégée du registre à partir des codes SNOMED exposés par la vue v_condition.
 */
@Service
public class RegistreService {

    private static final Pattern CODE_SNOMED = Pattern.compile(
            "^" + Pattern.quote(PerimetreRecherche.PREFIXE_SNOMED) + "\\d{6,18}$");

    private final EntrepotOmopRepository entrepotOmopRepository;
    private final AuditService auditService;
    private final ConfidentialityPolicy confidentialityPolicy;

    public RegistreService(EntrepotOmopRepository entrepotOmopRepository, AuditService auditService,
                           ConfidentialityPolicy confidentialityPolicy) {
        this.entrepotOmopRepository = entrepotOmopRepository;
        this.auditService = auditService;
        this.confidentialityPolicy = confidentialityPolicy;
    }

    public RegistryResponse consulterRegistre(String pathology, Authentication authentication) {
        if (pathology == null || !CODE_SNOMED.matcher(pathology.strip()).matches()) {
            throw new IllegalArgumentException("Un code SNOMED CT valide est requis.");
        }
        String code = pathology.strip();
        auditService.tracer(authentication, "CONSULTATION_REGISTRE", "registres", "codeSNOMED=" + code);

        List<Map<String, Object>> lignes = entrepotOmopRepository.lignes("""
                SELECT region, count(DISTINCT person_id) AS effectif
                FROM recherche_vues.v_condition
                WHERE condition_source_value = :pathology
                GROUP BY region
                ORDER BY region
                """, new MapSqlParameterSource("pathology", code));
        if (lignes.isEmpty()) {
            throw new ResourceNotFoundException("Aucun registre trouvé pour ce code SNOMED CT.");
        }

        List<CohortStatsResponse.Aggregate> indicateurs = new ArrayList<>();
        long total = 0;
        for (Map<String, Object> ligne : lignes) {
            String region = (String) ligne.get("region");
            long effectif = ((Number) ligne.get("effectif")).longValue();
            total += effectif;
            indicateurs.add(new CohortStatsResponse.Aggregate("Région " + region.toUpperCase(),
                    confidentialityPolicy.maskCount(effectif), "personnes"));
        }
        indicateurs.add(0, new CohortStatsResponse.Aggregate("Effectif total",
                confidentialityPolicy.maskCount(total), "personnes"));

        return new RegistryResponse(code, code,
                "Effectifs agrégés par région pour ce code SNOMED CT.", indicateurs);
    }
}
