package com.g1.msidentiteins.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Établissement codes an affectation may use ({@code identity.etablissements.codes}, env
 * {@code ETABLISSEMENTS_CODES}, comma-separated). Defaults to G3's reference list
 * ({@code ms-entrepot-omop/data/etablissements.csv}), so {@code etablissement_actif} in the tokens
 * always carries a code the other services know. An empty list turns the check off (any code accepted).
 */
@ConfigurationProperties("identity.etablissements")
public record EtablissementProperties(List<String> codes) {

    public EtablissementProperties {
        codes = codes == null ? List.of() : codes.stream()
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .map(code -> code.toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    public boolean checkEnabled() {
        return !codes.isEmpty();
    }

    /**
     * The reference spelling of {@code code} (case ignored), the code itself when the check is off,
     * or empty if it is not in the list.
     */
    public Optional<String> canonical(String code) {
        String value = code.trim();
        if (!checkEnabled()) {
            return Optional.of(value);
        }
        String upper = value.toUpperCase(Locale.ROOT);
        return codes.contains(upper) ? Optional.of(upper) : Optional.empty();
    }
}
