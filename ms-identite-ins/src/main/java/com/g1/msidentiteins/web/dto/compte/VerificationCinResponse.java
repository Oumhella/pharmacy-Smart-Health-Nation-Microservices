package com.g1.msidentiteins.web.dto.compte;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.g1.msidentiteins.entity.StatutCompte;

/**
 * Answer of {@code GET /comptes/pharmaciens/verification-cin}: whether a CIN already has an account,
 * whatever its role. Details are given only for a PHARMACIEN account; any other account (patient,
 * super admin, other professional) is just {@code exists: true}, so nothing about it leaks.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VerificationCinResponse(boolean exists, PharmacienTrouve pharmacien) {

    public static VerificationCinResponse libre() {
        return new VerificationCinResponse(false, null);
    }

    public static VerificationCinResponse autreCompte() {
        return new VerificationCinResponse(true, null);
    }

    public static VerificationCinResponse pharmacien(Long id, StatutCompte statut, String inpe) {
        return new VerificationCinResponse(true, new PharmacienTrouve(id, statut, inpe));
    }

    /** The existing pharmacist account: its id, status (ACTIF / INACTIF) and INPE. */
    public record PharmacienTrouve(Long id, StatutCompte statut, String inpe) {
    }
}
