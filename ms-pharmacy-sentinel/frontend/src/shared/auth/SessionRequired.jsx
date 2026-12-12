import React, { useEffect, useState } from 'react';
import { setDevToken } from './session';
import LoginButton from './LoginButton';
import { startLogin } from './oauth';

const portalUrl = import.meta.env.VITE_PORTAL_URL;
const autoLoginAttemptKey = 'pharmacy-auto-login-attempted';

export default function SessionRequired({ roleLabel }) {
  const [loginError, setLoginError] = useState('');
  const returnTo = window.location.pathname + window.location.search;

  useEffect(() => {
    if (import.meta.env.DEV) return;
    if (sessionStorage.getItem(autoLoginAttemptKey) === '1') return;
    sessionStorage.setItem(autoLoginAttemptKey, '1');
    void startLogin(returnTo).catch(() => {
      sessionStorage.removeItem(autoLoginAttemptKey);
      setLoginError('Impossible de démarrer la connexion à G1. Réessayez avec le bouton ci-dessous.');
    });
  }, [returnTo]);

  function connect(event) {
    event.preventDefault();
    const token = new FormData(event.currentTarget).get('token').trim();
    if (token) {
      setDevToken(token);
      window.location.reload();
    }
  }
  return <section className="panel session">
    <h2>Connexion à G1 en cours</h2>
    <p>Sentinel ouvre sa propre session sécurisée pour votre compte {roleLabel}. Si la redirection ne démarre pas, utilisez le bouton ci-dessous.</p>
    {loginError && <p role="alert">{loginError}</p>}
    <LoginButton returnTo={returnTo} />
    {portalUrl && <a className="button primary" href={portalUrl}>Ouvrir le portail global</a>}
    {import.meta.env.DEV && <form className="session-form" onSubmit={connect}>
      <label>Jeton de développement<input name="token" type="password" autoComplete="off" required /></label>
      <button className="button primary">Ouvrir l’espace</button>
    </form>}
  </section>;
}
