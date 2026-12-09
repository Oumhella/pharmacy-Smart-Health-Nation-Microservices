import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Award, RefreshCw, Search, X } from 'lucide-react';
import { StatusBadge } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type { PageResponse, RegistryItem, RegistryStatus, RiskClass } from '../types';
import { describeApiError, formatDate, formatDateTime } from '../utils/formatters';

const PAGE_SIZE = 10;

export function PublicRegistryPage() {
  const [qInput, setQInput] = useState('');
  const [appliedQ, setAppliedQ] = useState('');
  const [status, setStatus] = useState<RegistryStatus | ''>('');
  const [riskClass, setRiskClass] = useState<RiskClass | ''>('');
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PageResponse<RegistryItem> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selected, setSelected] = useState<RegistryItem | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await s2Api.searchPublicRegistry({
        q: appliedQ,
        status,
        riskClass,
        page,
        size: PAGE_SIZE,
      });
      setData(res);
    } catch (err) {
      setError(describeApiError(err, 'Impossible de charger le registre public.'));
    } finally {
      setLoading(false);
    }
  }, [appliedQ, status, riskClass, page]);

  useEffect(() => {
    void load();
  }, [load]);

  function handleSearchSubmit(e: FormEvent) {
    e.preventDefault();
    setPage(0);
    setAppliedQ(qInput.trim());
  }

  function handleReset() {
    setQInput('');
    setAppliedQ('');
    setStatus('');
    setRiskClass('');
    setPage(0);
  }

  async function openDetail(item: RegistryItem) {
    setSelected(item);
    setDetailLoading(true);
    setDetailError(null);
    try {
      const fresh = await s2Api.getPublicRegistryEntry(item.aiId);
      setSelected(fresh);
    } catch (err) {
      setDetailError(describeApiError(err, 'Impossible de charger la fiche du certificat.'));
    } finally {
      setDetailLoading(false);
    }
  }

  const items = data?.content ?? [];
  const total = data?.totalElements ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>Registre public des DM-IA certifiés</h1>
          <p className="page-subtitle">
            Liste officielle des systèmes d&apos;IA médicale certifiés ou suspendus. Consultation libre, sans compte.
          </p>
        </div>
        <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
          <RefreshCw size={15} />
          Actualiser
        </button>
      </div>

      <section className="card">
        <form className="toolbar" onSubmit={handleSearchSubmit}>
          <div className="field" style={{ flex: '1 1 260px' }}>
            <label htmlFor="registry-q">Recherche</label>
            <input
              id="registry-q"
              type="text"
              className="text-input"
              placeholder="Nom de l'IA, organisation, certificat..."
              value={qInput}
              onChange={(e) => setQInput(e.target.value)}
            />
          </div>

          <div className="field">
            <label htmlFor="registry-status">Statut</label>
            <select
              id="registry-status"
              className="select-input"
              value={status}
              onChange={(e) => {
                setPage(0);
                setStatus(e.target.value as RegistryStatus | '');
              }}
            >
              <option value="">Tous</option>
              <option value="CERTIFIED">Certifié</option>
              <option value="SUSPENDED">Suspendu</option>
            </select>
          </div>

          <div className="field">
            <label htmlFor="registry-risk">Classe de risque</label>
            <select
              id="registry-risk"
              className="select-input"
              value={riskClass}
              onChange={(e) => {
                setPage(0);
                setRiskClass(e.target.value as RiskClass | '');
              }}
            >
              <option value="">Toutes</option>
              <option value="LOW">Faible</option>
              <option value="MEDIUM">Modéré</option>
              <option value="HIGH">Élevé</option>
            </select>
          </div>

          <button type="submit" className="btn btn-primary">
            <Search size={15} />
            Filtrer
          </button>

          {(appliedQ || status || riskClass) && (
            <button type="button" className="btn" onClick={handleReset}>
              Réinitialiser
            </button>
          )}
        </form>

        {error && <div className="error-banner">{error}</div>}

        {loading && !data ? (
          <div className="empty-state">Chargement du registre public...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">Aucun dispositif médical d&apos;IA ne correspond à ces critères.</div>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Certificat</th>
                    <th>Système IA</th>
                    <th>Organisation</th>
                    <th>Risque</th>
                    <th>Statut</th>
                    <th>Certifié le</th>
                    <th>Recertification</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((item) => (
                    <tr key={item.aiId} className="clickable-row" onClick={() => void openDetail(item)}>
                      <td>
                        <code>{item.certificateNumber}</code>
                      </td>
                      <td>
                        <strong>{item.name}</strong>
                        <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                          {item.aiId} · v{item.version}
                        </div>
                      </td>
                      <td>{item.organization}</td>
                      <td>
                        <StatusBadge status={item.riskClass} />
                      </td>
                      <td>
                        <StatusBadge status={item.status} />
                      </td>
                      <td>{formatDate(item.certifiedAt)}</td>
                      <td>{formatDate(item.nextRecertificationAt)}</td>
                      <td>
                        <button
                          type="button"
                          className="btn btn-sm"
                          onClick={(e) => {
                            e.stopPropagation();
                            void openDetail(item);
                          }}
                        >
                          Fiche
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="pagination">
              <span>
                {total} résultat{total > 1 ? 's' : ''} · Page {page + 1} / {totalPages}
              </span>
              <div style={{ display: 'flex', gap: '0.5rem' }}>
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={page <= 0 || loading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Précédent
                </button>
                <button
                  type="button"
                  className="btn btn-sm"
                  disabled={page + 1 >= totalPages || loading}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Suivant
                </button>
              </div>
            </div>
          </>
        )}
      </section>

      {selected && (
        <div
          className="modal-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label={`Certificat ${selected.certificateNumber}`}
          onClick={() => setSelected(null)}
        >
          <div className="modal-card stack" onClick={(e) => e.stopPropagation()}>
            <div className="page-header" style={{ marginBottom: 0 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '0.6rem' }}>
                <Award size={20} color="var(--teal)" strokeWidth={1.75} />
                <div>
                  <h2 style={{ fontSize: '1.1rem' }}>{selected.name}</h2>
                  <p className="page-subtitle">
                    Certificat <code>{selected.certificateNumber}</code>
                  </p>
                </div>
              </div>
              <button type="button" className="btn btn-sm" onClick={() => setSelected(null)} aria-label="Fermer">
                <X size={15} />
              </button>
            </div>

            {detailLoading && <p style={{ fontSize: '0.85rem', color: 'var(--text-muted)' }}>Actualisation...</p>}
            {detailError && <div className="error-banner">{detailError}</div>}

            <div className="kv-list">
              <div>
                <div className="kv-label">Identifiant IA</div>
                <div className="kv-value">
                  <code>{selected.aiId}</code>
                </div>
              </div>
              <div>
                <div className="kv-label">Version</div>
                <div className="kv-value">{selected.version}</div>
              </div>
              <div>
                <div className="kv-label">Organisation</div>
                <div className="kv-value">{selected.organization}</div>
              </div>
              <div>
                <div className="kv-label">Statut</div>
                <div className="kv-value">
                  <StatusBadge status={selected.status} />
                </div>
              </div>
              <div>
                <div className="kv-label">Classe de risque</div>
                <div className="kv-value">
                  <StatusBadge status={selected.riskClass} />
                </div>
              </div>
              <div>
                <div className="kv-label">Certifié le</div>
                <div className="kv-value">{formatDate(selected.certifiedAt)}</div>
              </div>
              <div>
                <div className="kv-label">Prochaine recertification</div>
                <div className="kv-value">{formatDate(selected.nextRecertificationAt)}</div>
              </div>
              {selected.suspendedAt && (
                <div>
                  <div className="kv-label">Suspendu le</div>
                  <div className="kv-value">{formatDateTime(selected.suspendedAt)}</div>
                </div>
              )}
            </div>

            <div className="info-banner" style={{ marginBottom: 0 }}>
              Registre public minimal : aucun document technique, jeu de test ou identifiant personnel n&apos;est exposé.
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
