import { getAccessToken, getDevToken, getTokenClaims } from './session';

const clientId = import.meta.env.VITE_OAUTH_CLIENT_ID || 'pharmacy-sentinel';
const gatewayUrl = import.meta.env.VITE_IDENTITY_GATEWAY_URL || 'http://localhost:8080';
const callbackUrl = import.meta.env.VITE_OAUTH_REDIRECT_URI || 'http://localhost:5173/auth/callback';
const postLogoutRedirectUrl = import.meta.env.VITE_OAUTH_POST_LOGOUT_REDIRECT_URI || `${window.location.origin}/`;
const verifierKey = 'pharmacy-oauth-verifier';
const stateKey = 'pharmacy-oauth-state';
const returnToKey = 'pharmacy-oauth-return-to';
const refreshTokenKey = 'pharmacy-oauth-refresh-token';
const accessTokenKey = 'token';
const idTokenKey = 'pharmacy-id-token';
const autoLoginAttemptKey = 'pharmacy-auto-login-attempted';
let callbackExchange;
let refreshExchange;

function authError(message, status = 401) {
  const error = new Error(message);
  error.status = status;
  return error;
}

function clearExpiredSession() {
  sessionStorage.removeItem(accessTokenKey);
  sessionStorage.removeItem(idTokenKey);
  sessionStorage.removeItem(refreshTokenKey);
  // Remove credentials left by older builds.
  localStorage.removeItem(accessTokenKey);
  localStorage.removeItem(idTokenKey);
}

function base64Url(bytes) {
  let binary = '';
  bytes.forEach(byte => { binary += String.fromCharCode(byte); });
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export async function startLogin(returnTo = window.location.pathname + window.location.search) {
  const verifier = base64Url(crypto.getRandomValues(new Uint8Array(32)));
  const state = base64Url(crypto.getRandomValues(new Uint8Array(24)));
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier));
  const challenge = base64Url(new Uint8Array(digest));

  sessionStorage.setItem(verifierKey, verifier);
  sessionStorage.setItem(stateKey, state);
  sessionStorage.setItem(returnToKey, returnTo.startsWith('/') && !returnTo.startsWith('//') ? returnTo : '/');

  const authorize = new URL('/oauth2/authorize', gatewayUrl);
  authorize.search = new URLSearchParams({
    response_type: 'code',
    client_id: clientId,
    scope: 'openid',
    redirect_uri: callbackUrl,
    state,
    code_challenge: challenge,
    code_challenge_method: 'S256',
  });
  window.location.assign(authorize.toString());
}

export function finishLogin() {
  if (!callbackExchange) callbackExchange = exchangeAuthorizationCode();
  return callbackExchange;
}

async function exchangeAuthorizationCode() {
  const params = new URLSearchParams(window.location.search);
  const code = params.get('code');
  const returnedState = params.get('state');
  const expectedState = sessionStorage.getItem(stateKey);
  const verifier = sessionStorage.getItem(verifierKey);
  if (params.has('error')) throw new Error(params.get('error_description') || params.get('error'));
  if (!code || !returnedState || returnedState !== expectedState || !verifier) {
    throw new Error('La réponse de connexion est invalide ou a expiré. Relancez la connexion.');
  }

  const response = await fetch(`${gatewayUrl}/oauth2/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'authorization_code',
      client_id: clientId,
      code,
      redirect_uri: callbackUrl,
      code_verifier: verifier,
    }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) {
    throw new Error(result.error_description || result.message || 'Échange du code contre le jeton impossible.');
  }

  sessionStorage.setItem(accessTokenKey, result.access_token);
  if (result.id_token) sessionStorage.setItem(idTokenKey, result.id_token);
  else sessionStorage.removeItem(idTokenKey);
  if (result.refresh_token) sessionStorage.setItem(refreshTokenKey, result.refresh_token);
  else sessionStorage.removeItem(refreshTokenKey);
  sessionStorage.removeItem('pharmacy-dev-token');
  sessionStorage.removeItem(autoLoginAttemptKey);
  let returnTo = sessionStorage.getItem(returnToKey) || '/';
  if (returnTo === '/') {
    const roles = getTokenClaims(result.access_token).roles || [];
    if (roles.includes('PHARMACIEN') && !roles.includes('ADMIN_PHARMACIE')) {
      returnTo = '/pharmacien';
    }
  }
  sessionStorage.removeItem(verifierKey);
  sessionStorage.removeItem(stateKey);
  sessionStorage.removeItem(returnToKey);
  return returnTo;
}

/** Refreshes an expiring public-client session. G1 rotates refresh tokens, so callers share one request. */
export async function refreshAccessToken(expectedAccessToken) {
  const currentToken = sessionStorage.getItem(accessTokenKey);
  if (expectedAccessToken && currentToken && expectedAccessToken !== currentToken) return currentToken;
  if (refreshExchange) return refreshExchange;

  const refreshToken = sessionStorage.getItem(refreshTokenKey);
  if (!refreshToken) throw authError('La session a expiré. Reconnectez-vous.');

  const exchange = (async () => {
    let response;
    try {
      response = await fetch(`${gatewayUrl}/oauth2/token`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({
          grant_type: 'refresh_token',
          client_id: clientId,
          refresh_token: refreshToken,
        }),
      });
    } catch {
      throw authError('Impossible de joindre G1 pour renouveler la session. Réessayez.', 503);
    }

    const result = await response.json().catch(() => null);
    if (response.status === 400 || response.status === 401) {
      clearExpiredSession();
      throw authError('La session a expiré. Reconnectez-vous.');
    }
    if (!response.ok) {
      throw authError('G1 ne peut pas renouveler la session pour le moment. Réessayez.', response.status || 503);
    }
    // G1 rotates refresh tokens: never keep using the token that was just consumed.
    if (!result?.access_token || !result.refresh_token) {
      clearExpiredSession();
      throw authError('G1 a retourné une réponse de renouvellement incomplète. Reconnectez-vous.');
    }

    sessionStorage.setItem(accessTokenKey, result.access_token);
    sessionStorage.setItem(refreshTokenKey, result.refresh_token);
    if (result.id_token) sessionStorage.setItem(idTokenKey, result.id_token);
    return result.access_token;
  })();

  refreshExchange = exchange;
  try {
    return await exchange;
  } finally {
    if (refreshExchange === exchange) refreshExchange = null;
  }
}

/** Adds the current access token, renews it near expiry, and retries one unauthorized response. */
export async function authenticatedFetch(url, options = {}, fallbackToken) {
  const devToken = import.meta.env.DEV ? getDevToken() : null;
  let accessToken = getAccessToken() || (import.meta.env.DEV ? fallbackToken : null);
  const usingDevToken = Boolean(devToken && accessToken === devToken);

  if (accessToken && !usingDevToken) {
    const expiresAt = Number(getTokenClaims(accessToken).exp);
    if (Number.isFinite(expiresAt) && expiresAt <= Math.floor(Date.now() / 1000) + 45) {
      try {
        accessToken = await refreshAccessToken(accessToken);
      } catch (error) {
        if (error.status === 401) throw error;
        // An access token that is still valid can serve this request while G1 recovers.
      }
    }
  }

  const send = bearer => {
    const headers = new Headers(options.headers || {});
    if (bearer) headers.set('Authorization', `Bearer ${bearer}`);
    else headers.delete('Authorization');
    return fetch(url, { ...options, headers });
  };

  let response = await send(accessToken);
  if (response.status === 401 && accessToken && !usingDevToken) {
    accessToken = await refreshAccessToken(accessToken);
    response = await send(accessToken);
  }
  return response;
}

export async function logoutFromG1() {
  const idToken = sessionStorage.getItem(idTokenKey);
  const refreshToken = sessionStorage.getItem(refreshTokenKey);

  // Revoke the browser's refresh token first; logout must still continue if revocation fails.
  if (refreshToken) {
    try {
      await fetch(`${gatewayUrl}/oauth2/revoke`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({
          client_id: clientId,
          token: refreshToken,
          token_type_hint: 'refresh_token',
        }),
      });
    } catch {
      // The G1 logout endpoint below remains the authoritative session logout.
    }
  }

  sessionStorage.removeItem(accessTokenKey);
  sessionStorage.removeItem(idTokenKey);
  sessionStorage.removeItem(refreshTokenKey);
  sessionStorage.removeItem('pharmacy-dev-token');
  localStorage.removeItem(accessTokenKey);
  localStorage.removeItem(idTokenKey);

  if (!idToken) {
    window.location.assign('/');
    return;
  }

  const logout = new URL('/connect/logout', gatewayUrl);
  logout.search = new URLSearchParams({
    id_token_hint: idToken,
    client_id: clientId,
    post_logout_redirect_uri: postLogoutRedirectUrl,
  });
  window.location.assign(logout.toString());
}
