import { apiFetch, apiFetchResponse, MODE_DEMO } from "./client";
import {
  extraireCsvMock,
  extraireJsonMock,
  getCohortStatsMock,
  searchRegistryMock,
} from "./cohortesMock";
import { LIBELLES_REGION, type Domaine, type PerimetreRecherche, type Region } from "../types/perimetre";

export interface CohortAggregate {
  label: string;
  value: number | null;
  unit?: string;
}

export interface CohortStats {
  projectId: number;
  patientCount: number | null;
  byRegion: { region: string; count: number | null }[];
  aggregates: CohortAggregate[];
  updatedAt: string | null;
}

interface StatistiquesCohorte {
  projetId: number;
  perimetre: PerimetreRecherche;
  total: number | null;
  parRegion: { valeur: string; effectif: number | null }[];
  parSexe: { valeur: string; effectif: number | null }[];
  parTrancheAge: { valeur: string; effectif: number | null }[];
  calculeLe: string;
}

export interface ExtractionResult {
  extractionId: number;
  projetId: number;
  domaine: Domaine;
  colonnes: string[];
  lignes: Record<string, unknown>[];
  nbLignes: number;
  tronquee: boolean;
  limiteLignes: number;
  dateExtraction: string;
}

export interface CsvExtraction {
  blob: Blob;
  filename: string;
  tronquee: boolean;
}

export interface RegistryResult {
  pathologie: string;
  libelle: string;
  description: string | null;
  indicators: CohortAggregate[];
}

function estRegion(region: string): region is Region {
  return Object.prototype.hasOwnProperty.call(LIBELLES_REGION, region);
}

function libelleRegion(region: string): string {
  return estRegion(region) ? LIBELLES_REGION[region] : region;
}

export async function getCohortStats(projectId: number): Promise<CohortStats> {
  if (MODE_DEMO) return getCohortStatsMock(projectId);
  const stats = await apiFetch<StatistiquesCohorte>(`/projects/${projectId}/cohort/stats`);
  return {
    projectId: stats.projetId,
    patientCount: stats.total,
    byRegion: stats.parRegion.map(({ valeur, effectif }) => ({
      region: libelleRegion(valeur),
      count: effectif,
    })),
    aggregates: [
      ...stats.parSexe.map(({ valeur, effectif }) => ({
        label: `Par sexe · ${valeur}`,
        value: effectif,
        unit: "personnes",
      })),
      ...stats.parTrancheAge.map(({ valeur, effectif }) => ({
        label: `Par tranche d’âge · ${valeur}`,
        value: effectif,
        unit: "personnes",
      })),
    ],
    updatedAt: stats.calculeLe,
  };
}

export function extraireJson(projectId: number, domaine: Domaine): Promise<ExtractionResult> {
  if (MODE_DEMO) return extraireJsonMock(projectId, domaine);
  return apiFetch<ExtractionResult>(`/projects/${projectId}/extractions?format=JSON`, {
    method: "POST",
    body: JSON.stringify({ domaine }),
  });
}

export async function extraireCsv(projectId: number, domaine: Domaine): Promise<CsvExtraction> {
  if (MODE_DEMO) return extraireCsvMock(projectId, domaine);
  const response = await apiFetchResponse(`/projects/${projectId}/extractions?format=CSV`, {
    method: "POST",
    body: JSON.stringify({ domaine }),
  });
  const disposition = response.headers.get("Content-Disposition") ?? "";
  const filename = /filename="([^"]+)"/i.exec(disposition)?.[1]
    ?? `projet-${projectId}-${domaine.toLowerCase()}-extraction.csv`;
  return {
    blob: await response.blob(),
    filename,
    tronquee: response.headers.get("X-Extraction-Tronquee") === "true",
  };
}

export function searchRegistry(pathology: string): Promise<RegistryResult> {
  if (MODE_DEMO) return searchRegistryMock(pathology);
  const query = new URLSearchParams({ pathologie: pathology });
  return apiFetch<RegistryResult>(`/registres?${query}`);
}
