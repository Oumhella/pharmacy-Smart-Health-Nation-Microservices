export const ROLES = {
  CHERCHEUR: 'CHERCHEUR',
  AGENT_AGENCE: 'AGENT_AGENCE',
  MEMBRE_COMITE_CERT: 'MEMBRE_COMITE_CERT',
} as const;

export type PlatformRole = (typeof ROLES)[keyof typeof ROLES] | (string & {});

export interface AuthUser {
  uid: string;
  email?: string;
  roles: string[];
  exp?: number;
}

export function decodeJwtUser(token: string): AuthUser | null {
  const parts = token.split('.');
  if (parts.length !== 3 || !parts[1]) return null;

  try {
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), '=');
    const binary = window.atob(padded);
    const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0));
    const payload = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;

    const uid = typeof payload.uid === 'string' && payload.uid ? payload.uid : typeof payload.sub === 'string' ? payload.sub : '';
    if (!uid) return null;

    const rawRoles = payload.roles;
    const roles = Array.isArray(rawRoles)
      ? rawRoles.filter((r): r is string => typeof r === 'string' && r.trim().length > 0)
      : typeof rawRoles === 'string' && rawRoles.trim().length > 0
        ? rawRoles.split(',').map((r) => r.trim()).filter(Boolean)
        : [];

    const exp = typeof payload.exp === 'number' ? payload.exp : undefined;
    if (exp !== undefined && exp * 1000 <= Date.now()) {
      return null;
    }

    return {
      uid,
      email: typeof payload.email === 'string' ? payload.email : undefined,
      roles,
      exp,
    };
  } catch {
    return null;
  }
}
