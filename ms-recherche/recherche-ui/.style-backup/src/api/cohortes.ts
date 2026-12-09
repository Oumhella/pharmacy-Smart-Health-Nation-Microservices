import { apiFetch } from "./client";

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

export interface ExtractionResult {
  projectId: number;
  status: string;
  generatedAt: string | null;
  authorizedRecordCount: number | null;
  aggregates: CohortAggregate[];
  restrictions: string[];
}

export interface RegistryResult {
  pathologie: string;
  libelle: string;
  description: string | null;
  indicators: CohortAggregate[];
}

export async function getCohortStats(projectId: number): Promise<CohortStats> {
  return apiFetch<CohortStats>(`/projects/${projectId}/cohort/stats`);
}

export async function getAuthorizedExtraction(
  projectId: number,
): Promise<ExtractionResult> {
  return apiFetch<ExtractionResult>(`/projects/${projectId}/extract`);
}

export async function searchRegistry(
  pathology: string,
): Promise<RegistryResult> {
  return apiFetch<RegistryResult>(
    `/registres/${encodeURIComponent(pathology)}`,
  );
}
