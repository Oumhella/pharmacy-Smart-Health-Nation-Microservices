// Jeton JWT fourni par le groupe INS (stocké par le portail / la page de casting).
const TOKEN_KEY = "token";

export type Role = "CHERCHEUR" | "COMITE_RECHERCHE";

export function getToken(): string | null {
  return window.localStorage.getItem(TOKEN_KEY);
}

/** Rôles lus dans le claim "roles" (affichage uniquement : le backend revérifie toujours). */
export function getRoles(): string[] {
  const token = getToken();
  const payload = token?.split(".")[1];
  if (!payload) return [];
  try {
    const json = window.atob(payload.replace(/-/g, "+").replace(/_/g, "/"));
    const roles: unknown = JSON.parse(json).roles;
    if (typeof roles === "string") return [roles];
    return Array.isArray(roles) ? roles.filter((r): r is string => typeof r === "string") : [];
  } catch {
    return [];
  }
}
