package com.g3.msrecherche.dto.chercheur;

import com.g3.msrecherche.entity.Chercheur;

import java.time.Instant;

/**
 * Réponse du profil professionnel du chercheur.
 * Ne contient pas le nom ni l'e-mail (restent dans le JWT).
 */
public record ChercheurResponse(
        String uid,
        String organisme,
        String fonction,
        String specialite,
        String diplome,
        String orcid,
        String telephone,
        String lienPublications,
        String justificatifNom,
        Instant dateCreation,
        Instant dateMiseAJour
) {
    public static ChercheurResponse from(Chercheur c) {
        return new ChercheurResponse(
                c.getUid(),
                c.getOrganisme(),
                c.getFonction(),
                c.getSpecialite(),
                c.getDiplome(),
                c.getOrcid(),
                c.getTelephone(),
                c.getLienPublications(),
                c.getJustificatifNom(),
                c.getDateCreation(),
                c.getDateMiseAJour()
        );
    }
}
