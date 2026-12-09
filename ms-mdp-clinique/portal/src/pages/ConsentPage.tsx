import React, { useMemo, useState } from 'react';
import { ShieldCheck, UserCheck } from 'lucide-react';
import { decodeJwt, getStoredToken, updateResearchConsent } from '../api/mdpClient';

export const ConsentPage: React.FC = () => {
  const token = useMemo(() => getStoredToken() ?? '', []);
  const decoded = useMemo(() => (token ? decodeJwt(token) : null), [token]);
  const ins = decoded?.ins ?? decoded?.sub ?? '';

  const [granted, setGranted] = useState(false);
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState<{ kind: 'success' | 'error'; text: string } | null>(null);

  const handleToggle = async (nextValue: boolean) => {
    setGranted(nextValue);
    if (!token || !ins) {
      setNotice({
        kind: 'error',
        text: 'Session non authentifiée. Veuillez accéder au portail depuis votre espace citoyen.',
      });
      return;
    }
    setSaving(true);
    setNotice(null);
    try {
      const updated = await updateResearchConsent(ins, nextValue, token);
      setGranted(updated.granted);
      setNotice({
        kind: 'success',
        text: updated.granted
          ? 'Consentement activé : votre dossier pourra être partagé sous forme pseudonymisée pour la recherche médicale.'
          : 'Consentement retiré : vos données ne seront plus partagées pour la recherche médicale.',
      });
    } catch (err) {
      setGranted(!nextValue);
      setNotice({
        kind: 'error',
        text: err instanceof Error ? err.message : 'Échec de la mise à jour du consentement.',
      });
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="view-container">
      <section className="section-hero">
        <div className="hero-badge">
          <ShieldCheck size={12} /> Protection des données · Loi 09-08
        </div>
        <h2>Consentement à la recherche médicale</h2>
        <p>
          Gérez votre autorisation de réutilisation pseudonymisée de votre dossier médical pour la
          recherche scientifique.
        </p>
      </section>

      {!token && (
        <div className="alert alert-error">
          Session non authentifiée. Veuillez accéder à ce portail depuis votre espace citoyen.
        </div>
      )}

      <section className="card">
        <div className="card-header">
          <h3 className="card-title">
            <UserCheck size={18} /> Préférence de partage
          </h3>
          <span className="status-pill">{saving ? 'Enregistrement…' : granted ? 'Activé' : 'Désactivé'}</span>
        </div>

        <div className="consent-row">
          <div>
            <strong>Partager mon dossier de manière pseudonymisée pour la recherche médicale</strong>
            <p style={{ fontSize: '0.88rem', color: 'var(--text-muted)', marginTop: '0.25rem' }}>
              Par défaut désactivé. Ce choix n&apos;affecte ni votre prise en charge médicale ni vos
              remboursements d&apos;assurance maladie.
            </p>
          </div>
          <input
            type="checkbox"
            className="consent-toggle"
            aria-label="Consentement à la recherche"
            checked={granted}
            disabled={saving || !token}
            onChange={(e) => handleToggle(e.target.checked)}
          />
        </div>

        {notice && (
          <div
            className={`alert ${notice.kind === 'success' ? 'alert-success' : 'alert-error'}`}
            style={{ marginTop: '1rem' }}
          >
            {notice.text}
          </div>
        )}
      </section>
    </div>
  );
};
