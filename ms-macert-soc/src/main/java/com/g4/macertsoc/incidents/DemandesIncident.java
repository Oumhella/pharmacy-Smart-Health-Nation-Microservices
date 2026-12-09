package com.g4.macertsoc.incidents;

import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.TypeIncident;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Corps des requêtes et réponses courtes sur les incidents (§9.2, §9.3, §9.6, §9.8). JSON en snake_case. */
public final class DemandesIncident {

    private DemandesIncident() {
    }

    /** §9.2 : {@code etablissement_id} vient du jeton, jamais du corps. */
    public record Declaration(
            @NotNull(message = "Obligatoire.") TypeIncident type,
            @NotBlank(message = "Obligatoire.") @Size(max = 200, message = "200 caractères maximum.") String titre,
            @NotBlank(message = "Obligatoire.") @Size(max = 4000, message = "4 000 caractères maximum.") String description,
            @NotNull(message = "Obligatoire.") Instant dateDetection,
            @NotNull(message = "Obligatoire.") Gravite graviteEstimee,
            @Size(max = 64, message = "64 caractères maximum.") String iaId,
            @Size(max = 500, message = "500 caractères maximum.") String perimetre) {
    }

    public record DeclarationCreee(String numero, StatutIncident statut, String etablissementId,
                                   Instant dateDeclaration, Instant echeanceQualification) {
    }

    /** §9.8 : corps facultatif ; absent = l'appelant s'assigne l'incident. */
    public record Assignation(@Size(max = 64, message = "64 caractères maximum.") String analysteUid) {
    }

    public record AssignationFaite(String numero, StatutIncident statut, String analyste) {
    }

    /** §9.3. */
    public record Qualification(
            @NotNull(message = "Obligatoire.") TypeIncident type,
            @NotNull(message = "Obligatoire.") Gravite gravite,
            @Size(max = 64, message = "64 caractères maximum.") String iaId,
            // 20 au plus : limite de S2 sur M2 (numéros de la forme CERT-IA-AAAA-NNN), sinon S2 refuserait M2.
            @Size(max = 20, message = "20 caractères maximum.") String certificatId,
            @Size(max = 500, message = "500 caractères maximum.") String perimetre,
            @NotBlank(message = "Obligatoire.") @Size(max = 2000, message = "2 000 caractères maximum.") String justification) {
    }

    public record QualificationFaite(String numero, StatutIncident statut, StatutNotificationM2 notificationM2) {
    }

    public record FausseAlerte(
            @NotBlank(message = "Obligatoire.") @Size(max = 2000, message = "2 000 caractères maximum.") String justification) {
    }

    /** §9.6. */
    public record Cloture(
            @NotBlank(message = "Obligatoire.") @Size(max = 2000, message = "2 000 caractères maximum.") String causeRacine,
            @NotBlank(message = "Obligatoire.") @Size(max = 2000, message = "2 000 caractères maximum.") String mesures,
            @Size(max = 2000, message = "2 000 caractères maximum.") String lecons,
            @NotNull(message = "Obligatoire (true ou false).") Boolean notificationCndp,
            @NotNull(message = "Obligatoire (true ou false).") Boolean signalementMacertNational) {
    }

    /** Réponse des actions qui ne changent que le statut (fausse alerte, clôture). */
    public record StatutChange(String numero, StatutIncident statut, Instant date) {
    }
}
