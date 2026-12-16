/**
 * Connexion déléguée à G1 (Smart Health ID) : OAuth 2 code d'autorisation + PKCE S256, client public
 * (aucun secret dans le navigateur), jetons de rafraîchissement à usage unique (rotation).
 *
 * Les jetons restent en sessionStorage (jamais dans une URL ni un journal) : ils disparaissent à la
 * fermeture de l'onglet. Le jeton d'accès (15 min) est renouvelé 60 s avant son expiration.
 */
import { CONFIG } from "./config";
import { sha256 } from "./sha256";

const CLE_SESSION = "macert.session";
const CLE_PKCE = "macert.pkce";

export type Session = {
  accessToken: string;
  refreshToken?: string;
  /** Expiration du jeton d'accès (ms depuis l'époque). */
  expireLe: number;
};

/** Claims lues dans le jeton G1 (la signature est vérifiée par S3, pas par le navigateur). */
export type Claims = {
  sub: string;
  uid?: string;
  email?: string;
  roles?: string[];
  etablissements?: string[];
  etablissement_actif?: string;
  exp?: number;
};

const base64url = (octets: Uint8Array) =>
  btoa(String.fromCharCode(...octets)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

const aleatoire = (n: number) => base64url(crypto.getRandomValues(new Uint8Array(n)));

export async function challengeS256(verifier: string) {
  const data = new TextEncoder().encode(verifier);
  const empreinte = globalThis.crypto?.subtle
    ? new Uint8Array(await crypto.subtle.digest("SHA-256", data))
    : sha256(data);
  return base64url(empreinte);
}

export function decoderClaims(jeton: string): Claims {
  const partie = jeton.split(".")[1] ?? "";
  const binaire = atob(partie.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(partie.length / 4) * 4, "="));
  return JSON.parse(new TextDecoder().decode(Uint8Array.from(binaire, (c) => c.charCodeAt(0)))) as Claims;
}

export function lireSession(): Session | null {
  try {
    const brut = sessionStorage.getItem(CLE_SESSION);
    return brut ? (JSON.parse(brut) as Session) : null;
  } catch {
    return null;
  }
}

function enregistrer(s: Session | null) {
  if (s) sessionStorage.setItem(CLE_SESSION, JSON.stringify(s));
  else sessionStorage.removeItem(CLE_SESSION);
}

/**
 * Étape 1 : redirection vers la page de connexion G1 (CIN + code OTP).
 *
 * `etablissement` : code G1 de l'établissement actif voulu, envoyé dans le paramètre `etablissement_id`
 * de /oauth2/authorize ; G1 le recopie dans la claim `etablissement_actif` s'il est autorisé pour le
 * compte (sinon `invalid_request`). Sans lui, G1 ne remplit la claim que si le compte n'a qu'un établissement.
 */
export async function demarrerConnexion(etablissement?: string) {
  const verifier = aleatoire(48);
  const state = aleatoire(16);
  sessionStorage.setItem(CLE_PKCE, JSON.stringify({ verifier, state, retour: window.location.pathname }));
  const url = new URL(CONFIG.g1.authorizeUrl, window.location.origin);
  url.searchParams.set("response_type", "code");
  url.searchParams.set("client_id", CONFIG.g1.clientId);
  url.searchParams.set("scope", CONFIG.g1.scope);
  url.searchParams.set("redirect_uri", CONFIG.g1.redirectUri);
  url.searchParams.set("state", state);
  url.searchParams.set("code_challenge", await challengeS256(verifier));
  url.searchParams.set("code_challenge_method", "S256");
  if (etablissement) url.searchParams.set("etablissement_id", etablissement);
  navigation.aller(url.toString());
}

/** Redirection du navigateur (isolée pour être observée dans les tests). */
export const navigation = {
  aller: (url: string) => window.location.assign(url),
};

async function demanderJeton(formulaire: Record<string, string>): Promise<Session> {
  const reponse = await fetch(CONFIG.g1.tokenUrl, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded", Accept: "application/json" },
    body: new URLSearchParams({ client_id: CONFIG.g1.clientId, ...formulaire }),
  });
  if (!reponse.ok) throw new Error(`G1 a refusé la demande de jeton (HTTP ${reponse.status}).`);
  const json = (await reponse.json()) as { access_token: string; refresh_token?: string; expires_in?: number };
  const session: Session = {
    accessToken: json.access_token,
    refreshToken: json.refresh_token,
    expireLe: Date.now() + (json.expires_in ?? 900) * 1000,
  };
  enregistrer(session);
  return session;
}

/**
 * Étape 2 : retour de G1 sur l'URL de rappel avec ?code=&state=. Renvoie la session, null si l'URL
 * n'est pas un retour de G1. Lève une erreur si G1 a refusé ou si le state ne correspond pas.
 */
export async function traiterRetour(): Promise<Session | null> {
  const params = new URLSearchParams(window.location.search);
  const code = params.get("code");
  const erreur = params.get("error");
  if (!code && !erreur) return null;
  const attendu = JSON.parse(sessionStorage.getItem(CLE_PKCE) ?? "null") as { verifier: string; state: string; retour: string } | null;
  sessionStorage.removeItem(CLE_PKCE);
  window.history.replaceState(null, "", attendu?.retour && attendu.retour !== "/auth/callback" ? attendu.retour : "/");
  if (erreur) throw new Error(`Connexion refusée par G1 (${erreur}).`);
  if (!attendu || params.get("state") !== attendu.state) throw new Error("Retour de G1 inattendu (state différent) : reconnectez-vous.");
  return demanderJeton({
    grant_type: "authorization_code",
    code: code!,
    redirect_uri: CONFIG.g1.redirectUri,
    code_verifier: attendu.verifier,
  });
}

/** Nouveau jeton d'accès (et nouveau jeton de rafraîchissement : rotation). */
export async function rafraichir(): Promise<Session | null> {
  const s = lireSession();
  if (!s?.refreshToken) return null;
  try {
    return await demanderJeton({ grant_type: "refresh_token", refresh_token: s.refreshToken });
  } catch {
    enregistrer(null);
    return null;
  }
}

/** Jeton d'accès valide (renouvelé s'il expire dans moins de 60 s), ou null. */
export async function jetonValide(): Promise<string | null> {
  const s = lireSession();
  if (!s) return null;
  if (s.expireLe - Date.now() > 60_000) return s.accessToken;
  return (await rafraichir())?.accessToken ?? null;
}

export async function deconnecter() {
  const s = lireSession();
  enregistrer(null);
  if (s?.refreshToken) {
    try {
      await fetch(CONFIG.g1.revokeUrl, {
        method: "POST",
        headers: { "Content-Type": "application/x-www-form-urlencoded" },
        body: new URLSearchParams({ client_id: CONFIG.g1.clientId, token: s.refreshToken, token_type_hint: "refresh_token" }),
      });
    } catch {
      /* G1 injoignable : la session locale est déjà effacée */
    }
  }
}
