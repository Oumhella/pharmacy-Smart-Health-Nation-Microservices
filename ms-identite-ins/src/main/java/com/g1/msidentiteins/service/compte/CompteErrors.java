package com.g1.msidentiteins.service.compte;

import com.g1.msidentiteins.web.BadRequestException;
import com.g1.msidentiteins.web.BusinessRuleException;
import com.g1.msidentiteins.web.ConflictException;
import com.g1.msidentiteins.web.ForbiddenException;
import com.g1.msidentiteins.web.NotFoundException;

/**
 * Business errors of the account domain. The exception type fixes the HTTP status:
 * 400 invalid input, 404 not found, 409 conflict with existing data/state, 422 business rule.
 * Rendered in the uniform error format by the exception advice.
 */
final class CompteErrors {

    private CompteErrors() {
    }

    /** 404. Same answer whether the id does not exist or belongs to another role (no information leak). */
    static NotFoundException compteIntrouvable(Long id) {
        return new NotFoundException("COMPTE_INTROUVABLE", "Compte introuvable : " + id);
    }

    /** 404. */
    static NotFoundException affectationIntrouvable(Long id) {
        return new NotFoundException("AFFECTATION_INTROUVABLE", "Affectation introuvable : " + id);
    }

    /** 409. */
    static ConflictException emailDejaUtilise() {
        return new ConflictException("EMAIL_DEJA_UTILISE", "Cette adresse e-mail est déjà utilisée.");
    }

    /** 409: the CIN belongs to another account. */
    static ConflictException cinDejaUtilise() {
        return new ConflictException("CIN_DEJA_UTILISE", "Ce CIN est déjà utilisé par un autre compte.");
    }

    /** 409: a role is being added to the account of this CIN, but the e-mail sent is not the account's. */
    static ConflictException emailDifferentPourCeCin() {
        return new ConflictException("EMAIL_DIFFERENT_POUR_CE_CIN",
                "Un compte existe déjà pour ce CIN avec une autre adresse e-mail.");
    }

    /** 409: the account already has this role. */
    static ConflictException roleDejaAttribue(Object role) {
        return new ConflictException("ROLE_DEJA_ATTRIBUE", "Ce compte a déjà le rôle " + role + ".");
    }

    /** 422: a role cannot be added to a deactivated account. */
    static BusinessRuleException compteInactif() {
        return new BusinessRuleException("COMPTE_INACTIF",
                "Le compte de ce CIN est désactivé : impossible de lui ajouter un rôle.");
    }

    /** 422: SUPER_ADMIN accounts are administrator-only accounts. */
    static BusinessRuleException compteAdministrateurExclusif() {
        return new BusinessRuleException("COMPTE_ADMINISTRATEUR_EXCLUSIF",
                "Un compte SUPER_ADMIN ne peut pas avoir d'autre rôle (et inversement).");
    }

    /** 409 (matricule, numéro d'ordre...). */
    static ConflictException identifiantDejaUtilise(String champ) {
        return new ConflictException("IDENTIFIANT_DEJA_UTILISE",
                "La valeur de « " + champ + " » est déjà utilisée par un autre compte.");
    }

    /** 409. */
    static ConflictException affectationEnDouble(String etablissementId) {
        return new ConflictException("AFFECTATION_EN_DOUBLE",
                "Ce compte est déjà affecté à l'établissement " + etablissementId + ".");
    }

    /** 409: a receptionist already has an ACTIVE affectation. */
    static ConflictException affectationActiveExistante() {
        return new ConflictException("AFFECTATION_ACTIVE_EXISTANTE",
                "Un réceptionniste ne peut avoir qu'une seule affectation active.");
    }

    /** 400: inconsistent dates in the request. */
    static BadRequestException datesMandatInvalides() {
        return new BadRequestException("DATES_MANDAT_INVALIDES",
                "La date de fin de mandat ne peut pas précéder la date de début.");
    }

    /** 400: the service value is not valid for this role. */
    static BadRequestException serviceAffectationInvalide(String detail) {
        return new BadRequestException("SERVICE_AFFECTATION_INVALIDE", detail);
    }

    /** 400: the code is not in the platform's établissement list (G3's reference list). */
    static BadRequestException etablissementInconnu(String etablissementId, java.util.List<String> codes) {
        return new BadRequestException("ETABLISSEMENT_INCONNU",
                "Établissement inconnu : " + etablissementId + ". Codes acceptés : " + String.join(", ", codes) + ".");
    }

    /** 422: this role may not have établissement affectations at all. */
    static BusinessRuleException affectationNonAutorisee(Object role) {
        return new BusinessRuleException("AFFECTATION_NON_AUTORISEE",
                "Les comptes " + role + " ne peuvent pas avoir d'affectation d'établissement.");
    }

    /** 422: deactivating this account would leave the platform without an active super admin. */
    static BusinessRuleException dernierSuperAdmin() {
        return new BusinessRuleException("DERNIER_SUPER_ADMIN",
                "Impossible de désactiver le dernier super administrateur actif.");
    }

    /** 404: no MPI identity has this INS (patient account creation). */
    static NotFoundException identiteIntrouvable(String ins) {
        return new NotFoundException("IDENTITE_INTROUVABLE", "Aucune identité patient pour l'INS " + ins + ".");
    }

    /** 422: the identity was merged; the account must be linked to the surviving one. */
    static BusinessRuleException identiteFusionnee(String ins, String mergedIntoIns) {
        return new BusinessRuleException("IDENTITE_FUSIONNEE",
                "L'identité " + ins + " a été fusionnée dans " + mergedIntoIns + " : utilisez cet INS.");
    }

    /** 422: the identity has no CNIE, so there is no CIN to log in with (e.g. a provisional identity). */
    static BusinessRuleException identiteSansCnie(String ins) {
        return new BusinessRuleException("IDENTITE_SANS_CNIE",
                "L'identité " + ins + " n'a pas de CNIE : impossible de créer un compte de connexion.");
    }

    /** 409: this MPI identity already has an account. */
    static ConflictException identiteDejaLiee(String ins) {
        return new ConflictException("IDENTITE_DEJA_LIEE", "L'identité " + ins + " a déjà un compte.");
    }

    /**
     * 403: a receptionist may only change accounts whose sole role is PATIENT (changing the e-mail
     * of a doctor's account would hand over their login).
     */
    static ForbiddenException compteReserveAuxAdministrateurs() {
        return new ForbiddenException("COMPTE_RESERVE_ADMINISTRATEUR",
                "Ce compte a d'autres rôles que PATIENT : seul un administrateur peut le modifier.");
    }

    /** 422: the role is not handled by this service. */
    static BusinessRuleException roleNonSupporte(Object role) {
        return new BusinessRuleException("ROLE_NON_SUPPORTE",
                "Le rôle " + role + " n'est pas géré par ce service.");
    }
}
