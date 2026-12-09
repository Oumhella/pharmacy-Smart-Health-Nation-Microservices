import { useCallback, useEffect, useMemo, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { useAuth } from '../../../shared/auth/AuthContext';
import { StatusBadge } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type { IndicatorsResponse } from '../types';
import { describeApiError, formatDateTime } from '../utils/formatters';

function formatDays(value: number | null | undefined): string {
  if (value === null || value === undefined) return '—';
  return `${value} j`;
}

export function IndicatorsPage() {
  const { token } = useAuth();

  const [data, setData] = useState<IndicatorsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      const res = await s2Api.getIndicators(token);
      setData(res);
    } catch (err) {
      setError(describeApiError(err, 'Impossible de charger les indicateurs S2.'));
    } finally {
      setLoading(false);
    }
  }, [token]);

  useEffect(() => {
    void load();
  }, [load]);

  const statusEntries = useMemo(() => {
    if (!data) return [];
    return Object.entries(data.dossiersByStatus);
  }, [data]);

  const maxStatusCount = useMemo(
    () => Math.max(1, ...statusEntries.map(([, count]) => count)),
    [statusEntries],
  );

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>Indicateurs de certification</h1>
          <p className="page-subtitle">
            Suivi de l&apos;activité de certification. Données agrégées, sans information individuelle.
          </p>
        </div>
        <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
          <RefreshCw size={15} />
          Actualiser
        </button>
      </div>

      {error && <div className="error-banner">{error}</div>}

      {loading && !data ? (
        <div className="card">
          <div className="empty-state">Chargement des indicateurs...</div>
        </div>
      ) : data ? (
        <>
          <div className="grid-3">
            <section className="card kpi">
              <span className="kpi-label">IA médicales certifiées</span>
              <span className="kpi-value">{data.certifiedCount}</span>
              <span className="kpi-note">
                Dont secteur public : <strong>{data.publicSectorCertifiedCount}</strong>
              </span>
            </section>

            <section className="card kpi">
              <span className="kpi-label">IA médicales suspendues</span>
              <span className="kpi-value" style={{ color: data.suspendedCount > 0 ? 'var(--warning)' : undefined }}>
                {data.suspendedCount}
              </span>
              <span className="kpi-note">
                Incidents en cours d&apos;examen : <strong>{data.suspensionCases.open}</strong>
              </span>
            </section>

            <section className="card kpi">
              <span className="kpi-label">Délai moyen d&apos;instruction</span>
              <span className="kpi-value">{formatDays(data.averageProcessingDays)}</span>
              <span className="kpi-note">
                Hors compléments : <strong>{formatDays(data.averageProcessingDaysExcludingComplements)}</strong> ·{' '}
                {data.decidedDossiers} dossier(s) décidé(s)
              </span>
            </section>
          </div>

          <section className="card stack">
            <div style={{ display: 'flex', alignItems: 'baseline', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.5rem' }}>
              <h2>Répartition des dossiers par statut</h2>
              <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                Données au {formatDateTime(data.asOf)}
              </span>
            </div>

            <div className="stack" style={{ gap: '0.6rem' }}>
              {statusEntries.map(([status, count]) => {
                const widthPct = count === 0 ? 0 : Math.max(3, Math.round((count / maxStatusCount) * 100));
                return (
                  <div key={status} className="bar-row">
                    <div>
                      <StatusBadge status={status} />
                    </div>
                    <div className="bar-track">
                      <div className="bar-fill" style={{ width: `${widthPct}%` }} />
                    </div>
                    <strong style={{ textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>{count}</strong>
                  </div>
                );
              })}
            </div>
          </section>

          <div className="grid-2">
            <section className="card stack">
              <div>
                <h2>Incidents signalés</h2>
                <p className="page-subtitle">Objectif : décision du comité sous 30 jours.</p>
              </div>
              <div className="kv-list">
                <div>
                  <div className="kv-label">Cas ouverts</div>
                  <div className="kv-value">{data.suspensionCases.open}</div>
                </div>
                <div>
                  <div className="kv-label">Cas résolus</div>
                  <div className="kv-value">{data.suspensionCases.resolved}</div>
                </div>
                <div>
                  <div className="kv-label">Résolus sous 30 jours</div>
                  <div className="kv-value">{data.suspensionCases.resolvedWithin30Days}</div>
                </div>
                <div>
                  <div className="kv-label">Délai moyen d&apos;examen</div>
                  <div className="kv-value">{formatDays(data.suspensionCases.averageReviewDays)}</div>
                </div>
              </div>
            </section>

            <section className="card stack">
              <div>
                <h2>Évaluations et transmissions</h2>
                <p className="page-subtitle">Décisions transmises au centre de cybersécurité (MACERT).</p>
              </div>
              <div className="kv-list">
                <div>
                  <div className="kv-label">Évaluations en cours</div>
                  <div className="kv-value">{data.evaluations.running}</div>
                </div>
                <div>
                  <div className="kv-label">Évaluations en échec</div>
                  <div className="kv-value">{data.evaluations.failed}</div>
                </div>
                <div>
                  <div className="kv-label">Transmissions en attente</div>
                  <div className="kv-value">{data.s3Deliveries.pending}</div>
                </div>
                <div>
                  <div className="kv-label">Transmissions en échec</div>
                  <div className="kv-value">{data.s3Deliveries.failed}</div>
                </div>
              </div>
            </section>
          </div>
        </>
      ) : null}
    </div>
  );
}
