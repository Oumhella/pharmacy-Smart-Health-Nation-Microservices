package com.g4.macertsoc.securite;

import java.util.List;

/**
 * Annuaire des référents enregistrés dans S3 (D8, §12.2) : un compte G1 est référent si son {@code uid}
 * y figure, quel que soit son rôle.
 * <p>
 * Implémentation : {@code com.g4.macertsoc.admin.AnnuaireReferentsBase}, adossée à la table des référents
 * qu'alimente l'administrateur (T28, {@code POST /admin/referents}).
 */
public interface AnnuaireReferents {

    /** Services dont ce compte est référent (titulaire ou suppléant) ; liste vide s'il ne l'est pas. */
    List<ServiceReferent> servicesDe(String uid);
}
