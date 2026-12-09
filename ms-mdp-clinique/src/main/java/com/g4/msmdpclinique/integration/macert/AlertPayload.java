package com.g4.msmdpclinique.integration.macert;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * The body of {@code POST /api/v1/macert/evenements} (S3 doc §11.2). S3 refuses unknown fields and wants snake_case,
 * so the names are fixed here and not left to the shared mapper. Never carries patient data.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AlertPayload(
        @JsonProperty("source") String source,
        @JsonProperty("type") String type,
        @JsonProperty("gravite_estimee") String graviteEstimee,
        @JsonProperty("date_detection") String dateDetection,
        @JsonProperty("compte_uid") String compteUid,
        @JsonProperty("etablissement_id") String etablissementId,
        @JsonProperty("cible") String cible,
        @JsonProperty("description") String description,
        @JsonProperty("references") List<String> references) {

    public static final String TYPE_ABNORMAL_ACCESS = "ACCES_ANORMAL";
    public static final String TYPE_OUT_OF_ESTABLISHMENT = "ACCES_HORS_ETABLISSEMENT";
    public static final String TARGET_ACCOUNT = "COMPTE";
}
