import type { StatutProjet } from "../../types/projet";

const LIBELLES: Record<StatutProjet, string> = {
  SOUMIS: "Soumis",
  EN_EVALUATION: "En évaluation",
  ACCEPTE: "Accepté",
  REFUSE: "Refusé",
};

export function libelleStatut(statut: StatutProjet): string {
  return LIBELLES[statut];
}

/** Pastille colorée du statut d'un projet. */
export default function StatutBadge({ statut }: { statut: StatutProjet }) {
  return <span className={`statut-badge statut-${statut.toLowerCase()}`}>{LIBELLES[statut]}</span>;
}
