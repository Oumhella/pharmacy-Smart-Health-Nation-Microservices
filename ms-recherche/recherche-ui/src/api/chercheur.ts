// API profil chercheur (Personne 1).
import { apiFetch } from "./client";

export interface ChercheurRequest {
  organisme: string;
  fonction: string;
  specialite?: string;
  diplome?: string;
  orcid?: string;
  telephone?: string;
  lienPublications?: string;
}

export interface ChercheurResponse {
  uid: string;
  organisme: string;
  fonction: string;
  specialite: string | null;
  diplome: string | null;
  orcid: string | null;
  telephone: string | null;
  lienPublications: string | null;
  justificatifNom: string | null;
  dateCreation: string;
  dateMiseAJour: string;
}

/** GET /profil — 404 si profil inexistant (première connexion). */
export async function getMonProfil(): Promise<ChercheurResponse> {
  return apiFetch<ChercheurResponse>("/profil");
}

/** PUT /profil — crée ou met à jour le profil. */
export async function enregistrerProfil(request: ChercheurRequest): Promise<ChercheurResponse> {
  return apiFetch<ChercheurResponse>("/profil", {
    method: "PUT",
    body: JSON.stringify(request),
  });
}

/** POST /profil/justificatif — upload du fichier justificatif de diplôme. */
export async function uploadJustificatif(fichier: File): Promise<ChercheurResponse> {
  const formData = new FormData();
  formData.append("fichier", fichier);
  const { getToken } = await import("../auth/token");
  const token = getToken();
  const BASE_URL = `${import.meta.env.VITE_API_BASE_URL ?? ""}/api/v1/recherche`;
  const response = await fetch(`${BASE_URL}/profil/justificatif`, {
    method: "POST",
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    body: formData,
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    const { ApiError } = await import("./client");
    throw new ApiError(response.status, body?.message ?? response.statusText);
  }
  return response.json();
}
