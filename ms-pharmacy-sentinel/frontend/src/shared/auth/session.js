const devTokenKey = 'pharmacy-dev-token';
const accessTokenKey = 'token';

// Access and refresh tokens must have the same tab lifetime. Older builds kept the
// access token in localStorage but its rotating refresh token in sessionStorage;
// a new tab could then pair one user's stale access token with no refresh token.
if (typeof window !== 'undefined') {
  localStorage.removeItem(accessTokenKey);
  localStorage.removeItem('pharmacy-id-token');
}

export function getAccessToken() {
  const localToken = import.meta.env.DEV ? getDevToken() : null;
  return localToken || sessionStorage.getItem(accessTokenKey);
}

export function getDevToken() {
  return sessionStorage.getItem(devTokenKey);
}

export function setDevToken(token) {
  sessionStorage.setItem(devTokenKey, token);
}

export function clearDevToken() {
  sessionStorage.removeItem(devTokenKey);
}

export function getTokenClaims(token = getAccessToken()) {
  try {
    const payload = token?.split('.')[1];
    if (!payload) return {};
    const bytes = Uint8Array.from(atob(payload.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes));
  } catch {
    return {};
  }
}
