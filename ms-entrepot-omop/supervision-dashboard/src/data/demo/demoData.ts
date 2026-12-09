import amoJson from "./amo.json";
import certificationJson from "./certification.json";
import dpiJson from "./dpi.json";
import fraudeJson from "./fraude.json";
import gouvernanceJson from "./gouvernance-ai.json";
import identiteJson from "./identite.json";
import macertJson from "./macert.json";
import pharmacieJson from "./pharmacie.json";
import type { QualityReportItem, StatsResponse } from "../../types/quality";
import type {
  CollecteResponse,
  ElementIndicateur,
  HistoriqueResponse,
  HubEnvelope,
  PointHistorique,
  SourceEtat,
  SourceIndicateurs,
} from "../../types/supervision";

interface MockEnvelope {
  source: string;
  genere_le: string;
  elements: Array<{
    code: string;
    libelle?: string;
    affichage?: string;
    donnees: unknown;
  }>;
}

const ENVELOPES: MockEnvelope[] = [
  dpiJson as MockEnvelope,
  amoJson as MockEnvelope,
  identiteJson as MockEnvelope,
  fraudeJson as MockEnvelope,
  pharmacieJson as MockEnvelope,
  certificationJson as MockEnvelope,
  gouvernanceJson as MockEnvelope,
  macertJson as MockEnvelope,
];

export function getDemoSources(): SourceEtat[] {
  return ENVELOPES.map((env) => ({
    source: env.source,
    statut: "joignable",
    derniere_collecte: env.genere_le,
    derniere_erreur: null,
    nb_elements: env.elements.length,
  }));
}

export function getDemoIndicateurs(
  source?: string,
  code?: string,
): SourceIndicateurs[] {
  return ENVELOPES.filter((env) => !source || env.source === source)
    .map((env) => {
      const elements: ElementIndicateur[] = env.elements
        .filter((el) => !code || el.code === code)
        .map((el) => ({
          code: el.code,
          libelle: el.libelle ?? null,
          affichage: el.affichage ?? null,
          donnees: el.donnees,
        }));
      return {
        source: env.source,
        statut: "joignable" as const,
        collecte_le: env.genere_le,
        elements,
      };
    })
    .filter((grp) => grp.elements.length > 0);
}

export function getDemoHistorique(
  source: string,
  code: string,
  du?: string,
  au?: string,
  limite = 1000,
): HistoriqueResponse {
  const env = ENVELOPES.find((e) => e.source === source);
  const el = env?.elements.find((x) => x.code === code);
  const baseDate = new Date(env?.genere_le ?? "2026-12-05T10:00:00Z");

  const points: PointHistorique[] = [];
  if (el) {
    const facteurs = [0.82, 0.88, 0.93, 0.97, 1.0];
    for (let i = 0; i < facteurs.length; i++) {
      const dt = new Date(baseDate.getTime() - (facteurs.length - 1 - i) * 86_400_000);
      const iso = dt.toISOString();
      if (du && iso < du) continue;
      if (au && iso > au) continue;

      let donneesPoint: unknown = el.donnees;
      if (
        typeof el.donnees === "object" &&
        el.donnees !== null &&
        !Array.isArray(el.donnees) &&
        typeof (el.donnees as Record<string, unknown>).valeur === "number"
      ) {
        const rec = el.donnees as Record<string, unknown>;
        donneesPoint = {
          ...rec,
          valeur: Math.round((rec.valeur as number) * facteurs[i]),
        };
      }
      points.push({ collecte_le: iso, donnees: donneesPoint });
    }
  }

  return {
    source,
    code,
    libelle: el?.libelle ?? code,
    affichage: el?.affichage ?? null,
    points: points.slice(0, limite),
  };
}

export function getDemoCollecte(): CollecteResponse {
  const res: CollecteResponse = {};
  for (const env of ENVELOPES) {
    res[env.source] = {
      source: env.source,
      statut: "ok",
      nb_elements: env.elements.length,
      duree_ms: 42,
      erreur: null,
    };
  }
  return res;
}

export function getDemoQualityReports(region?: string): QualityReportItem[] {
  const dateLot = "2026-12-06T12:00:00+00:00";
  const all: QualityReportItem[] = [
    {
      region: "region_fes",
      family: "completude",
      rule: "completude_person",
      table: "person",
      total: 374,
      defects: 0,
      date: dateLot,
      bloquant: false,
    },
    {
      region: "region_fes",
      family: "coherence",
      rule: "coherence_hba1c",
      table: "measurement",
      total: 290,
      defects: 4,
      date: dateLot,
      bloquant: false,
    },
    {
      region: "region_rabat",
      family: "coherence",
      rule: "coherence_visit_dates",
      table: "visit_occurrence",
      total: 1120,
      defects: 2,
      date: dateLot,
      bloquant: true,
    },
    {
      region: "region_rabat",
      family: "codage",
      rule: "codage_condition",
      table: "condition_occurrence",
      total: 640,
      defects: 18,
      date: dateLot,
      bloquant: false,
    },
    {
      region: "region_tanger",
      family: "codage",
      rule: "codage_sexe",
      table: "person",
      total: 373,
      defects: 0,
      date: dateLot,
      bloquant: false,
    },
  ];
  return region ? all.filter((item) => item.region === region) : all;
}

export function getDemoStats(): StatsResponse {
  return {
    region_fes: {
      person: 374,
      visit_occurrence: 1480,
      condition_occurrence: 610,
      measurement: 2890,
      drug_exposure: 920,
    },
    region_rabat: {
      person: 374,
      visit_occurrence: 1510,
      condition_occurrence: 640,
      measurement: 3020,
      drug_exposure: 950,
    },
    region_tanger: {
      person: 373,
      visit_occurrence: 1430,
      condition_occurrence: 585,
      measurement: 2740,
      drug_exposure: 880,
    },
  };
}

export function getDemoHub(): HubEnvelope {
  return {
    source: "hub",
    genere_le: "2026-12-07T19:30:00+00:00",
    elements: [
      {
        code: "hub_ingestion_par_jour",
        libelle: "Ingestion par jour",
        affichage: "courbe",
        donnees: {
          points: [
            { jour: "2026-12-03", dpi: 120 },
            { jour: "2026-12-04", dpi: 145 },
            { jour: "2026-12-05", dpi: 132 },
            { jour: "2026-12-06", dpi: 168 },
          ],
          unite: "dossiers",
        },
      },
      {
        code: "hub_ingestion_synthese",
        libelle: "Synthèse des ingestions",
        affichage: "tableau",
        donnees: {
          colonnes: ["source", "recus", "acceptes", "sans_region", "rejetes", "erreurs", "patients_distincts"],
          lignes: [["dpi", 565, 558, 2, 4, 1, 512]],
        },
      },
      {
        code: "hub_patients_par_region",
        libelle: "Patients par région",
        affichage: "tableau",
        donnees: {
          colonnes: ["region", "nb_patients"],
          lignes: [["national", 1121]],
        },
      },
      {
        code: "hub_prevalence_par_pathologie",
        libelle: "Prévalence par pathologie",
        affichage: "tableau",
        donnees: {
          colonnes: ["concept_id", "code_source", "nb_patients"],
          lignes: [
            [201826, "SNOMED|44054006", 74],
            [316866, "SNOMED|59621000", 118],
          ],
        },
      },
      {
        code: "hub_hba1c_par_region",
        libelle: "HbA1c par région",
        affichage: "tableau",
        donnees: {
          colonnes: ["region", "nb_mesures", "nb_patients", "valeur_moyenne", "valeur_mediane", "mesures_hors_plage"],
          lignes: [["national", 240, 185, 6.8, 6.5, 2]],
        },
      },
      {
        code: "hub_avertissements",
        libelle: "Avertissements",
        affichage: "texte",
        donnees: {
          texte:
            "Les indicateurs de prévalence et HbA1c reflètent l'état courant de l'entrepôt et ne sont pas filtrés historiquement par 'du'/'au'.",
        },
      },
    ],
  };
}
