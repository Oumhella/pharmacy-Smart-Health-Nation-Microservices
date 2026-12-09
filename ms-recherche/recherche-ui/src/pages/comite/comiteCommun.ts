// Éléments partagés par les pages du comité (Personne 2).
import { ApiError } from "../../api/client";
import type { StatutProjet } from "../../types/projet";
import type { Decision } from "../../types/comite";

export const STATUTS_A_EXAMINER: StatutProjet[] = ["SOUMIS", "EN_EVALUATION"];

export function estAExaminer(statut: StatutProjet): boolean {
  return STATUTS_A_EXAMINER.includes(statut);
}

/** Identifiant de projet lu dans l'URL ; une valeur invalide donne une erreur 404 lisible. */
export function lireIdProjet(brut: string | undefined): number {
  const id = Number(brut);
  if (!Number.isInteger(id) || id <= 0) {
    throw new ApiError(404, `Projet « ${brut ?? ""} » introuvable`);
  }
  return id;
}

/** État de navigation transmis de la page Décision à la page Détail après l'enregistrement. */
export interface EtatDecisionEnregistree {
  decisionEnregistree: Decision;
}
