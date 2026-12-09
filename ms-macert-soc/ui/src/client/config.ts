/**
 * Réglages du front définitif (variables Vite, lues à la construction).
 *
 *  VITE_MODE_API=reel        appels réels vers S3 (sinon : maquette, données simulées)
 *  VITE_API_BASE             préfixe des appels S3 (défaut : /api/v1/macert, même origine ou proxy Vite)
 *  VITE_G1_AUTHORIZE_URL     page de connexion G1 (défaut : http://localhost:8080/oauth2/authorize, via la gateway)
 *  VITE_G1_TOKEN_URL         échange du code et rafraîchissement (défaut : /oauth2/token, proxy Vite vers la gateway)
 *  VITE_G1_REVOKE_URL        révocation à la déconnexion (défaut : /oauth2/revoke)
 *  VITE_G1_CLIENT_ID         client public G1 du front (défaut : macert-soc, à déclarer chez G1)
 *  VITE_G1_REDIRECT_URI      URL de retour exacte déclarée chez G1 (défaut : <origine>/auth/callback)
 *  VITE_RAFRAICHISSEMENT_MS  rafraîchissement automatique des listes (défaut : 10 000 ms, tableau de bord SOC)
 */
const env = import.meta.env;

export const MODE_REEL = env.VITE_MODE_API === "reel";

const origine = typeof window === "undefined" ? "http://localhost:5176" : window.location.origin;

export const CONFIG = {
  apiBase: (env.VITE_API_BASE as string | undefined) ?? "/api/v1/macert",
  g1: {
    authorizeUrl: (env.VITE_G1_AUTHORIZE_URL as string | undefined) ?? "http://localhost:8080/oauth2/authorize",
    tokenUrl: (env.VITE_G1_TOKEN_URL as string | undefined) ?? "/oauth2/token",
    revokeUrl: (env.VITE_G1_REVOKE_URL as string | undefined) ?? "/oauth2/revoke",
    clientId: (env.VITE_G1_CLIENT_ID as string | undefined) ?? "macert-soc",
    redirectUri: (env.VITE_G1_REDIRECT_URI as string | undefined) ?? `${origine}/auth/callback`,
    scope: "openid",
  },
  rafraichissementMs: Number(env.VITE_RAFRAICHISSEMENT_MS ?? 10_000),
};
