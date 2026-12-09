// API de l'espace Chercheur — projets (Personne 1).
// En mode démo (VITE_USE_MOCKS=true), les appels utilisent les données simulées de projetsMock.ts.
import { apiFetch, MODE_DEMO } from "./client";
import {
  creerProjetMock,
  getProjetMock,
  listerMesProjetsMock,
  statistiquesProjetsMock,
} from "./projetsMock";
import type {
  CreerProjetRequest,
  PageResponse,
  ProjetDetail,
  ProjetResume,
  StatistiquesProjet,
  StatutProjet,
} from "../types/projet";

/**
 * GET /projects — projets du chercheur authentifié uniquement, paginé et filtrable par statut.
 * Le chercheur vient du JWT (jamais de l'URL) ; filtre et pagination sont faits côté serveur.
 */
export function listerMesProjets(
  statut: StatutProjet | null,
  page: number,
  taille: number,
): Promise<PageResponse<ProjetResume>> {
  if (MODE_DEMO) return listerMesProjetsMock(statut, page, taille);
  const params = new URLSearchParams({ page: String(page), taille: String(taille) });
  if (statut) params.set("statut", statut);
  return apiFetch<PageResponse<ProjetResume>>(`/projects?${params.toString()}`);
}

/** GET /projects/stats — nombre de mes projets par statut et derniers dépôts (accueil). */
export function statistiquesProjets(): Promise<StatistiquesProjet> {
  if (MODE_DEMO) return statistiquesProjetsMock();
  return apiFetch<StatistiquesProjet>("/projects/stats");
}

/** GET /projects/{id} — 404 si le projet n'existe pas ou n'appartient pas au chercheur. */
export function getProjet(id: number): Promise<ProjetDetail> {
  if (MODE_DEMO) return getProjetMock(id);
  return apiFetch<ProjetDetail>(`/projects/${id}`);
}

/** POST /projects — le statut initial et le chercheur sont choisis par le serveur, jamais par le client. */
export function creerProjet(request: CreerProjetRequest): Promise<ProjetDetail> {
  if (MODE_DEMO) return creerProjetMock(request);
  return apiFetch<ProjetDetail>("/projects", {
    method: "POST",
    body: JSON.stringify(request),
  });
}
