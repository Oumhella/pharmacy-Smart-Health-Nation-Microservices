import React, { useState } from 'react';
import { startLogin } from './oauth';

export default function LoginButton({ children = 'Se connecter avec G1', returnTo, className = 'button primary' }) {
  const [error, setError] = useState('');
  async function connect() {
    setError('');
    try {
      await startLogin(returnTo);
    } catch (cause) {
      setError(cause.message || 'Impossible de démarrer la connexion.');
    }
  }
  return <>
    <button type="button" className={className} onClick={connect}>{children}</button>
    {error && <p role="alert" className="error">{error}</p>}
  </>;
}
