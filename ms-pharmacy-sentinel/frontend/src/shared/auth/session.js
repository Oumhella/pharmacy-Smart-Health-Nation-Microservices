const devTokenKey = 'pharmacy-dev-token';

export function getAccessToken() {
  const localToken = import.meta.env.DEV ? getDevToken() : null;
  return localToken || localStorage.getItem('token');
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
