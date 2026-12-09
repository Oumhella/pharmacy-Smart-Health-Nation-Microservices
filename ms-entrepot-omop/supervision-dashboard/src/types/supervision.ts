export type StatutSource = "joignable" | "indisponible";

export interface DerniereErreur {
  erreur: string;
  date: string;
}

export interface SourceEtat {
  source: string;
  statut: StatutSource;
  derniere_collecte: string;
  derniere_erreur: DerniereErreur | null;
  nb_elements: number | null;
}

export interface ElementIndicateur {
  code: string;
  libelle: string | null;
  affichage: string | null;
  donnees: unknown;
}

export interface SourceIndicateurs {
  source: string;
  statut: StatutSource;
  collecte_le: string;
  elements: ElementIndicateur[];
}

export interface PointHistorique {
  collecte_le: string;
  donnees: unknown;
}

export interface HistoriqueResponse {
  source: string;
  code: string;
  libelle: string | null;
  affichage: string | null;
  points: PointHistorique[];
}

export interface ResumeCollecteSource {
  source: string;
  statut: "ok" | "echec" | "rejete";
  nb_elements: number | null;
  duree_ms: number;
  erreur: string | null;
}

export type CollecteResponse = Record<string, ResumeCollecteSource>;

export interface HubEnvelope {
  source: string;
  genere_le: string;
  elements: ElementIndicateur[];
}
