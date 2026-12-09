import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { apiRequest } from '../api/httpClient';
import { decodeJwtUser, ROLES, type AuthUser } from './jwt';

const STORAGE_KEY = 'token';

export interface DevPersona {
  id: string;
  label: string;
  uid: string;
  roles: string[];
}

export const DEV_PERSONAS: DevPersona[] = [
  { id: 'public', label: 'Grand public (non connecté)', uid: '', roles: [] },
  { id: 'researcher', label: 'Chercheur (u-1042)', uid: 'u-1042', roles: [ROLES.CHERCHEUR] },
  { id: 'researcher2', label: 'Chercheur 2 (u-2000)', uid: 'u-2000', roles: [ROLES.CHERCHEUR] },
  { id: 'agent', label: 'Évaluateur Agence (agent-1)', uid: 'agent-1', roles: [ROLES.AGENT_AGENCE] },
  { id: 'committee', label: 'Comité Certification (comite-1)', uid: 'comite-1', roles: [ROLES.MEMBRE_COMITE_CERT] },
  {
    id: 'staff',
    label: 'Agent + Comité (staff-1)',
    uid: 'staff-1',
    roles: [ROLES.AGENT_AGENCE, ROLES.MEMBRE_COMITE_CERT],
  },
];

interface AuthContextValue {
  token: string | null;
  user: AuthUser | null;
  activeDevPersonaId: string;
  authError: string | null;
  switching: boolean;
  hasRole: (role: string) => boolean;
  hasAnyRole: (...roles: string[]) => boolean;
  setToken: (token: string | null) => void;
  switchDevPersona: (personaId: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function readStoredToken(): string | null {
  return window.sessionStorage.getItem(STORAGE_KEY) || window.localStorage.getItem(STORAGE_KEY);
}

function persistToken(token: string | null): void {
  if (token) {
    window.sessionStorage.setItem(STORAGE_KEY, token);
  } else {
    window.sessionStorage.removeItem(STORAGE_KEY);
    window.localStorage.removeItem(STORAGE_KEY);
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setTokenState] = useState<string | null>(() => readStoredToken());
  const [activeDevPersonaId, setActiveDevPersonaId] = useState<string>(() => {
    const initial = readStoredToken();
    const decoded = initial ? decodeJwtUser(initial) : null;
    if (!decoded) return 'public';
    const match = DEV_PERSONAS.find(
      (p) => p.uid === decoded.uid && p.roles.join(',') === decoded.roles.join(','),
    );
    return match ? match.id : 'custom';
  });
  const [authError, setAuthError] = useState<string | null>(null);
  const [switching, setSwitching] = useState(false);

  const user = useMemo(() => (token ? decodeJwtUser(token) : null), [token]);

  const setToken = useCallback((next: string | null) => {
    persistToken(next);
    setTokenState(next);
    setAuthError(null);
  }, []);

  const logout = useCallback(() => {
    persistToken(null);
    setTokenState(null);
    setActiveDevPersonaId('public');
    setAuthError(null);
  }, []);

  const switchDevPersona = useCallback(async (personaId: string) => {
    const persona = DEV_PERSONAS.find((p) => p.id === personaId);
    if (!persona || persona.id === 'public') {
      logout();
      return;
    }
    setSwitching(true);
    setAuthError(null);
    try {
      const params = new URLSearchParams({
        uid: persona.uid,
        roles: persona.roles.join(','),
      });
      const res = await apiRequest<{ token: string }>(`/dev/token?${params.toString()}`);
      persistToken(res.token);
      setTokenState(res.token);
      setActiveDevPersonaId(persona.id);
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : 'Impossible de récupérer le jeton dev.');
    } finally {
      setSwitching(false);
    }
  }, [logout]);

  const hasRole = useCallback((role: string) => Boolean(user?.roles.includes(role)), [user]);
  const hasAnyRole = useCallback(
    (...roles: string[]) => roles.some((role) => Boolean(user?.roles.includes(role))),
    [user],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      token,
      user,
      activeDevPersonaId,
      authError,
      switching,
      hasRole,
      hasAnyRole,
      setToken,
      switchDevPersona,
      logout,
    }),
    [token, user, activeDevPersonaId, authError, switching, hasRole, hasAnyRole, setToken, switchDevPersona, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
