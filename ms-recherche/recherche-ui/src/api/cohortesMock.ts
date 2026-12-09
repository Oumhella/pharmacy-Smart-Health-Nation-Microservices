import { ApiError } from "./client";
import type {
  CohortStats,
  CsvExtraction,
  ExtractionResult,
  RegistryResult,
} from "./cohortes";
import type { Domaine } from "../types/perimetre";

const DEMO_PROJECT_ID = 4;
const DEMO_EXTRACTION_ID = 1;
const DEMO_DOMAINS: Domaine[] = ["PERSON", "VISIT"];
const SNOMED = "http://snomed.info/sct|";

const wait = <T>(value: T): Promise<T> =>
  new Promise((resolve) => setTimeout(() => resolve(value), 350));

function assertAcceptedProject(projectId: number): void {
  if (!Number.isSafeInteger(projectId) || projectId <= 0) {
    throw new ApiError(400, "Identifiant de projet invalide.");
  }
  if (projectId > 5) {
    throw new ApiError(404, "Projet introuvable ou accès non autorisé.");
  }
  if (projectId !== DEMO_PROJECT_ID) {
    throw new ApiError(409, `Le projet ${projectId} n'est pas accepté.`);
  }
}

function assertDemoDomain(domaine: Domaine): void {
  if (!DEMO_DOMAINS.includes(domaine)) {
    throw new ApiError(
      409,
      `Le domaine ${domaine} n'est pas inclus dans le périmètre validé du projet ${DEMO_PROJECT_ID}.`,
    );
  }
}

export async function getCohortStatsMock(projectId: number): Promise<CohortStats> {
  assertAcceptedProject(projectId);
  return wait({
    projectId,
    patientCount: 20,
    byRegion: [{ region: "FES", count: 20 }],
    aggregates: [
      { label: "Par sexe · FEMME", value: 20, unit: "personnes" },
      { label: "Par tranche d’âge · 30-34", value: 4, unit: "personnes" },
      { label: "Par tranche d’âge · 35-39", value: 5, unit: "personnes" },
      { label: "Par tranche d’âge · 40-44", value: 6, unit: "personnes" },
      { label: "Par tranche d’âge · 45-49", value: 5, unit: "personnes" },
    ],
    updatedAt: new Date().toISOString(),
  });
}

function createExtraction(projectId: number, domaine: Domaine): ExtractionResult {
  assertAcceptedProject(projectId);
  assertDemoDomain(domaine);

  if (domaine === "PERSON") {
    const colonnes = ["person_id", "gender", "year_of_birth", "region"];
    return {
      extractionId: DEMO_EXTRACTION_ID,
      projetId: projectId,
      domaine,
      colonnes,
      lignes: [
        { person_id: "DEMO-P-001", gender: "F", year_of_birth: 1988, region: "FES" },
        { person_id: "DEMO-P-002", gender: "F", year_of_birth: 1981, region: "FES" },
        { person_id: "DEMO-P-003", gender: "F", year_of_birth: 1976, region: "FES" },
      ],
      nbLignes: 3,
      tronquee: false,
      limiteLignes: 5000,
      dateExtraction: new Date().toISOString(),
    };
  }

  const colonnes = ["visit_occurrence_id", "person_id", "visit_start_date", "region"];
  return {
    extractionId: DEMO_EXTRACTION_ID,
    projetId: projectId,
    domaine,
    colonnes,
    lignes: [
      { visit_occurrence_id: "DEMO-V-001", person_id: "DEMO-P-001", visit_start_date: "2024-02-14", region: "FES" },
      { visit_occurrence_id: "DEMO-V-002", person_id: "DEMO-P-002", visit_start_date: "2024-06-03", region: "FES" },
    ],
    nbLignes: 2,
    tronquee: false,
    limiteLignes: 5000,
    dateExtraction: new Date().toISOString(),
  };
}

export async function extraireJsonMock(
  projectId: number,
  domaine: Domaine,
): Promise<ExtractionResult> {
  return wait(createExtraction(projectId, domaine));
}

function csvCell(value: unknown): string {
  const text = value === null || value === undefined ? "" : String(value);
  return /[",\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}

export async function extraireCsvMock(
  projectId: number,
  domaine: Domaine,
): Promise<CsvExtraction> {
  const extraction = createExtraction(projectId, domaine);
  const csv = [
    extraction.colonnes.map(csvCell).join(","),
    ...extraction.lignes.map((ligne) =>
      extraction.colonnes.map((colonne) => csvCell(ligne[colonne])).join(","),
    ),
  ].join("\r\n");

  return wait({
    blob: new Blob([`${csv}\r\n`], { type: "text/csv;charset=utf-8" }),
    filename: `projet-${projectId}-${domaine.toLowerCase()}-extraction-demo.csv`,
    tronquee: extraction.tronquee,
  });
}

const REGISTRES: Record<string, RegistryResult> = {
  [`${SNOMED}44054006`]: {
    pathologie: `${SNOMED}44054006`,
    libelle: "Diabète sucré de type 2",
    description: "Données agrégées de démonstration, sans données réelles de patients.",
    indicators: [
      { label: "Effectif · Fès", value: 42, unit: "personnes" },
      { label: "Effectif · Rabat", value: 31, unit: "personnes" },
      { label: "Effectif · Tanger", value: 18, unit: "personnes" },
    ],
  },
  [`${SNOMED}59621000`]: {
    pathologie: `${SNOMED}59621000`,
    libelle: "Hypertension essentielle",
    description: "Données agrégées de démonstration, sans données réelles de patients.",
    indicators: [
      { label: "Effectif · Fès", value: 36, unit: "personnes" },
      { label: "Effectif · Rabat", value: 29, unit: "personnes" },
      { label: "Effectif · Tanger", value: 16, unit: "personnes" },
    ],
  },
  [`${SNOMED}195967001`]: {
    pathologie: `${SNOMED}195967001`,
    libelle: "Asthme",
    description: "Données agrégées de démonstration, sans données réelles de patients.",
    indicators: [
      { label: "Effectif · Fès", value: 14, unit: "personnes" },
      { label: "Effectif · Rabat", value: 11, unit: "personnes" },
      { label: "Effectif · Tanger", value: 27, unit: "personnes" },
    ],
  },
};

export async function searchRegistryMock(pathology: string): Promise<RegistryResult> {
  const result = REGISTRES[pathology.trim()];
  if (!result) {
    throw new ApiError(404, `Aucun registre trouvé pour « ${pathology.trim()} ».`);
  }
  return wait(result);
}
