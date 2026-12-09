/**
 * Appels à S3 : jeton G1 (Bearer), Idempotency-Key sur chaque POST (§8.5), X-Correlation-ID (§8.2),
 * erreurs au format commun (§15) traduites pour l'écran (titre, conseil, rejouable).
 *
 * Un 401 déclenche un seul rafraîchissement du jeton puis le même appel (même Idempotency-Key) ;
 * s'il échoue encore, la session est terminée ({@link surSessionExpiree}).
 */
import { ERREURS, type ErreurAffichee } from "../api";
import { jetonValide, rafraichir } from "./auth";
import { CONFIG } from "./config";

export type Methode = "GET" | "POST" | "PATCH" | "PUT" | "DELETE";

export class ErreurHttp extends Error {
  constructor(readonly erreur: ErreurAffichee) {
    super(erreur.message);
  }
}

let surSessionExpiree: () => void = () => {};
export const quandSessionExpiree = (f: () => void) => {
  surSessionExpiree = f;
};

const uuid = () =>
  typeof crypto !== "undefined" && "randomUUID" in crypto
    ? crypto.randomUUID()
    : `${Date.now().toString(16)}-${Math.random().toString(16).slice(2)}`;

type Options = { corps?: unknown; formulaire?: FormData; accept?: string };

/** Erreur affichable à partir d'une réponse d'erreur de S3 ou de la gateway. */
export function erreurAffichee(statut: number, json: Partial<ErreurAffichee> | null, chemin: string, correlation: string): ErreurAffichee {
  const modele = ERREURS[String(statut) as keyof typeof ERREURS] ?? ERREURS[statut >= 500 ? "500" : "422"];
  const detail = (json as { details?: { field: string; message: string }[] } | null)?.details;
  return {
    ...modele,
    status: statut,
    error: json?.error ?? modele.error,
    code: json?.code ?? modele.code,
    message: json?.message ?? modele.message,
    // Les erreurs 400 et 422 portent un message utile pour corriger la saisie
    ...(statut === 400 || statut === 422 || statut === 404 || statut === 502 || statut === 504
      ? {
          titre: statut === 400 ? "Saisie refusée par le serveur" : (json?.message ?? modele.titre),
          conseil: detail?.length ? detail.map((d) => `${d.field} : ${d.message}`).join(" · ") : (json?.message ?? modele.conseil),
        }
      : {}),
    path: json?.path ?? `${CONFIG.apiBase}${chemin}`,
    timestamp: json?.timestamp ?? new Date().toISOString(),
    correlation_id: correlation,
  };
}

/** Appel brut : renvoie la Response (utile pour le PDF et les téléchargements). */
export async function appelerBrut(methode: Methode, chemin: string, options: Options = {}): Promise<Response> {
  const correlation = uuid();
  const cle = methode === "POST" ? uuid() : undefined;
  const envoyer = async (jeton: string | null) => {
    const entetes: Record<string, string> = { Accept: options.accept ?? "application/json", "X-Correlation-ID": correlation };
    if (jeton) entetes.Authorization = `Bearer ${jeton}`;
    if (cle) entetes["Idempotency-Key"] = cle;
    let body: BodyInit | undefined;
    if (options.formulaire) body = options.formulaire;
    else if (options.corps !== undefined) {
      entetes["Content-Type"] = "application/json";
      body = JSON.stringify(options.corps);
    }
    return fetch(`${CONFIG.apiBase}${chemin}`, { method: methode, headers: entetes, body });
  };

  let reponse: Response;
  try {
    reponse = await envoyer(await jetonValide());
    if (reponse.status === 401) {
      const neuf = await rafraichir();
      if (neuf) reponse = await envoyer(neuf.accessToken);
    }
  } catch {
    throw new ErreurHttp(erreurAffichee(503, { message: "Réseau ou gateway injoignable." }, chemin, correlation));
  }
  if (reponse.ok) return reponse;

  let json: Partial<ErreurAffichee> | null = null;
  try {
    json = (await reponse.json()) as Partial<ErreurAffichee>;
  } catch {
    /* corps vide ou non JSON (gateway) */
  }
  const erreur = erreurAffichee(reponse.status, json, chemin, reponse.headers.get("X-Correlation-ID") ?? correlation);
  if (reponse.status === 401) surSessionExpiree();
  throw new ErreurHttp(erreur);
}

export async function appeler<T>(methode: Methode, chemin: string, options: Options = {}): Promise<T> {
  const reponse = await appelerBrut(methode, chemin, options);
  if (reponse.status === 204) return undefined as T;
  const texte = await reponse.text();
  return (texte ? JSON.parse(texte) : undefined) as T;
}

/** Réponse paginée du §8.3 (S3 renvoie aussi les champs Spring : content, number, size, total_elements…). */
type PageApi<T> = { content: T[]; total?: number; total_elements?: number; page?: number; number?: number; total_pages?: number };

/** Lit toutes les pages d'une liste (100 par page), dans la limite de `max` éléments. */
export async function lireTout<T>(chemin: string, max = 500): Promise<T[]> {
  const sep = chemin.includes("?") ? "&" : "?";
  const tout: T[] = [];
  for (let page = 0; tout.length < max; page++) {
    const p = await appeler<PageApi<T> | T[]>("GET", `${chemin}${sep}page=${page}&size=100`);
    const contenu = Array.isArray(p) ? p : p.content;
    tout.push(...contenu);
    const total = Array.isArray(p) ? contenu.length : (p.total ?? p.total_elements ?? contenu.length);
    if (Array.isArray(p) || contenu.length < 100 || tout.length >= total) break;
  }
  return tout.slice(0, max);
}

/** Enregistre un fichier renvoyé par S3 (pièce jointe, rapport PDF) sous le nom donné. */
export async function telecharger(chemin: string, nom: string, accept = "*/*") {
  const reponse = await appelerBrut("GET", chemin, { accept });
  const url = URL.createObjectURL(await reponse.blob());
  const lien = document.createElement("a");
  lien.href = url;
  lien.download = nom;
  lien.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
