import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { CheckCircle2, FileText, Gavel, RefreshCw, XCircle } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useAuth } from '../../../shared/auth/AuthContext';
import { StatusBadge } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type {
  DecisionOutcome,
  DossierDetail,
  DossierStatus,
  DossierSummary,
  EvaluationReport,
  PageResponse,
} from '../types';
import { describeApiError, formatDate, formatDateTime } from '../utils/formatters';

const PAGE_SIZE = 10;

function formatRatio(value: unknown): string {
  if (typeof value === 'number') return value.toFixed(4).replace(/0+$/, '').replace(/\.$/, '');
  if (typeof value === 'string') return value;
  return '—';
}

export function CommitteeQueuePage() {
  const { token } = useAuth();

  const [statusFilter, setStatusFilter] = useState<DossierStatus | ''>('EVALUATED');
  const [page, setPage] = useState(0);
  const [queue, setQueue] = useState<PageResponse<DossierSummary> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [detail, setDetail] = useState<DossierDetail | null>(null);
  const [report, setReport] = useState<EvaluationReport | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  const [outcome, setOutcome] = useState<DecisionOutcome>('CERTIFIED');
  const [justification, setJustification] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  const loadQueue = useCallback(async () => {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      const res = await s2Api.listStaffDossiers(
        {
          status: statusFilter,
          page,
          size: PAGE_SIZE,
        },
        token,
      );
      setQueue(res);
    } catch (err) {
      setError(describeApiError(err, 'Impossible de charger la file du comité.'));
    } finally {
      setLoading(false);
    }
  }, [token, statusFilter, page]);

  useEffect(() => {
    void loadQueue();
  }, [loadQueue]);

  const loadSelected = useCallback(
    async (dossierId: string) => {
      if (!token) return;
      setSelectedId(dossierId);
      setDetailLoading(true);
      setDetailError(null);
      setReport(null);
      try {
        const [d, evals] = await Promise.all([
          s2Api.getDossierDetail(dossierId, token),
          s2Api.listDossierEvaluations(dossierId, token),
        ]);
        setDetail(d);
        const finalized = evals.find((ev) => ev.status === 'FINALIZED');
        if (finalized) {
          try {
            const frozenReport = await s2Api.getEvaluationReport(finalized.id, token);
            setReport(frozenReport);
          } catch {
            // If report isn't ready, keep detail visible without failing the whole panel
            setReport(null);
          }
        }
      } catch (err) {
        setDetailError(describeApiError(err, 'Impossible de charger le dossier et son rapport.'));
      } finally {
        setDetailLoading(false);
      }
    },
    [token],
  );

  async function handleDecide(e: FormEvent) {
    e.preventDefault();
    if (!token || !detail || !justification.trim()) return;
    setActionError(null);
    setActionSuccess(null);
    setSubmitting(true);
    try {
      const decision = await s2Api.submitCommitteeDecision(
        detail.id,
        { outcome, justification },
        token,
      );
      setJustification('');
      setActionSuccess(
        decision.certificateNumber
          ? `Décision ${decision.outcome} enregistrée — Certificat ${decision.certificateNumber} publié au registre.`
          : `Décision ${decision.outcome} enregistrée.`,
      );
      await Promise.all([loadQueue(), loadSelected(detail.id)]);
    } catch (err) {
      setActionError(describeApiError(err, "Impossible d'enregistrer la décision du comité."));
    } finally {
      setSubmitting(false);
    }
  }

  const items = queue?.content ?? [];
  const total = queue?.totalElements ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>Décisions du comité de certification</h1>
          <p className="page-subtitle">
            Examinez les rapports d&apos;évaluation figés et rendez la décision finale : certification ou refus.
          </p>
        </div>
        <button type="button" className="btn" onClick={() => void loadQueue()} disabled={loading}>
          <RefreshCw size={15} />
          Actualiser
        </button>
      </div>

      {actionError && <div className="error-banner" style={{ marginBottom: 0 }}>{actionError}</div>}
      {actionSuccess && <div className="success-banner" style={{ marginBottom: 0 }}>{actionSuccess}</div>}

      <section className="card">
        <div className="toolbar">
          <div className="field">
            <label htmlFor="committee-status">Filtre de statut</label>
            <select
              id="committee-status"
              className="select-input"
              value={statusFilter}
              onChange={(e) => {
                setPage(0);
                setStatusFilter(e.target.value as DossierStatus | '');
              }}
            >
              <option value="EVALUATED">En attente de décision</option>
              <option value="CERTIFIED">Certifiés</option>
              <option value="REJECTED">Refusés</option>
              <option value="">Tous les statuts</option>
            </select>
          </div>
        </div>

        {error && <div className="error-banner">{error}</div>}

        {loading && !queue ? (
          <div className="empty-state">Chargement de la file comité...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">Aucun dossier dans cette file pour le moment.</div>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Système IA</th>
                    <th>Type</th>
                    <th>Risque</th>
                    <th>Statut</th>
                    <th>Mis à jour</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((item) => (
                    <tr
                      key={item.id}
                      className="clickable-row"
                      onClick={() => void loadSelected(item.id)}
                      style={selectedId === item.id ? { background: 'var(--mint-soft)' } : undefined}
                    >
                      <td>
                        <strong>{item.aiName}</strong>
                        <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                          <code>{item.aiId}</code> · {item.organization}
                        </div>
                      </td>
                      <td>
                        <StatusBadge status={item.type} />
                      </td>
                      <td>
                        <StatusBadge status={item.riskClass} />
                      </td>
                      <td>
                        <StatusBadge status={item.status} />
                      </td>
                      <td>{formatDateTime(item.updatedAt)}</td>
                      <td>
                        <button
                          type="button"
                          className={`btn btn-sm ${selectedId === item.id ? 'btn-primary' : ''}`}
                          onClick={(e) => {
                            e.stopPropagation();
                            void loadSelected(item.id);
                          }}
                        >
                          Examiner
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="pagination">
              <span>
                {total} dossier{total > 1 ? 's' : ''} · Page {page + 1} / {totalPages}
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

      {selectedId && (
        <section className="card stack">
          {detailLoading && !detail ? (
            <div className="empty-state">Chargement du dossier et du rapport figé...</div>
          ) : detailError ? (
            <div className="error-banner" style={{ marginBottom: 0 }}>{detailError}</div>
          ) : detail ? (
            <>
              <div className="page-header" style={{ marginBottom: 0 }}>
                <div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                    <Gavel size={18} color="var(--teal)" />
                    <h2 style={{ fontSize: '1.1rem' }}>{detail.aiName}</h2>
                    <StatusBadge status={detail.status} />
                    <StatusBadge status={detail.riskClass} />
                  </div>
                  <p className="page-subtitle">
                    <code>{detail.aiId}</code> · v{detail.aiVersion} · {detail.organization} ·{' '}
                    <Link to={`/certification/dossiers/${detail.id}`}>Voir la fiche complète</Link>
                  </p>
                </div>
              </div>

              {report ? (
                <div
                  className="stack"
                  style={{
                    background: 'var(--mint-soft)',
                    border: '1px solid var(--border)',
                    borderRadius: 'var(--radius-md)',
                    padding: '1rem',
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '0.45rem' }}>
                      <FileText size={16} color="var(--teal)" />
                      <h3 style={{ fontSize: '0.98rem' }}>Rapport d&apos;évaluation figé ({report.mode})</h3>
                    </div>
                    <span className={`badge ${report.allThresholdsMet ? 'badge-success' : 'badge-warning'}`}>
                      {report.allThresholdsMet ? 'Tous les seuils atteints' : 'Seuils partiels'}
                    </span>
                  </div>

                  <div className="kv-list">
                    <div>
                      <div className="kv-label">Jeu scellé</div>
                      <div className="kv-value">
                        {report.testSet.name} ({report.testSet.recordCount} éch.)
                      </div>
                    </div>
                    <div>
                      <div className="kv-label">Finalisé par</div>
                      <div className="kv-value">
                        <code>{report.finalizedBy}</code>
                      </div>
                    </div>
                    <div>
                      <div className="kv-label">Finalisé le</div>
                      <div className="kv-value">{formatDateTime(report.finalizedAt)}</div>
                    </div>
                    <div>
                      <div className="kv-label">Sensibilité / Spécificité</div>
                      <div className="kv-value">
                        {formatRatio(report.metrics.sensitivity)} / {formatRatio(report.metrics.specificity)}
                      </div>
                    </div>
                  </div>

                  <div className="table-wrap">
                    <table className="table" style={{ background: 'var(--white)' }}>
                      <thead>
                        <tr>
                          <th>Critère</th>
                          <th>Seuil</th>
                          <th>Valeur</th>
                          <th>Indicateur</th>
                        </tr>
                      </thead>
                      <tbody>
                        {report.thresholdChecks.map((check) => (
                          <tr key={check.criterion}>
                            <td>
                              <code>{check.criterion}</code>
                            </td>
                            <td>{formatRatio(check.threshold)}</td>
                            <td>
                              <strong>{formatRatio(check.value)}</strong>
                            </td>
                            <td>
                              {check.passed ? (
                                <span className="badge badge-success">
                                  <CheckCircle2 size={12} /> Conforme
                                </span>
                              ) : (
                                <span className="badge badge-warning">
                                  <XCircle size={12} /> Hors seuil
                                </span>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>

                  {report.notes && (
                    <p style={{ fontSize: '0.85rem' }}>
                      <strong>Notes évaluateur :</strong> {report.notes}
                    </p>
                  )}
                  <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>{report.note}</p>
                </div>
              ) : (
                <div className="info-banner" style={{ marginBottom: 0 }}>
                  Aucun rapport finalisé trouvé pour ce dossier.
                </div>
              )}

              {detail.status === 'EVALUATED' && (
                <form
                  className="stack"
                  style={{ borderTop: '1px solid var(--border)', paddingTop: '1rem' }}
                  onSubmit={handleDecide}
                >
                  <h3 style={{ fontSize: '0.98rem' }}>Rendre la décision du comité</h3>

                  <div className="field" style={{ maxWidth: 360 }}>
                    <label htmlFor="decision-outcome">Décision</label>
                    <select
                      id="decision-outcome"
                      className="select-input"
                      value={outcome}
                      onChange={(e) => setOutcome(e.target.value as DecisionOutcome)}
                    >
                      <option value="CERTIFIED">Accorder la certification</option>
                      <option value="REJECTED">Refuser la certification</option>
                    </select>
                  </div>

                  <div className="field">
                    <label htmlFor="decision-justification">Justification obligatoire *</label>
                    <textarea
                      id="decision-justification"
                      className="textarea-input"
                      placeholder="Motifs cliniques, techniques et conformité aux seuils..."
                      value={justification}
                      onChange={(e) => setJustification(e.target.value)}
                      required
                    />
                  </div>

                  <div>
                    <button
                      type="submit"
                      className="btn btn-primary"
                      disabled={submitting || !justification.trim()}
                    >
                      <Gavel size={15} />
                      {submitting ? 'Enregistrement...' : 'Enregistrer la décision'}
                    </button>
                  </div>
                </form>
              )}

              {detail.decisions.length > 0 && (
                <div className="stack" style={{ gap: '0.5rem' }}>
                  <h3 style={{ fontSize: '0.95rem' }}>Décisions déjà enregistrées</h3>
                  <div className="table-wrap">
                    <table className="table">
                      <thead>
                        <tr>
                          <th>Version</th>
                          <th>Issue</th>
                          <th>Justification</th>
                          <th>Date</th>
                          <th>Certificat / Recertif.</th>
                        </tr>
                      </thead>
                      <tbody>
                        {detail.decisions.map((dec) => (
                          <tr key={dec.id}>
                            <td>v{dec.versionNo}</td>
                            <td>
                              <StatusBadge status={dec.outcome} />
                            </td>
                            <td>{dec.justification}</td>
                            <td>{formatDateTime(dec.decidedAt)}</td>
                            <td>
                              {dec.certificateNumber ? (
                                <>
                                  <code>{dec.certificateNumber}</code>{' '}
                                  {dec.nextRecertificationAt && `(${formatDate(dec.nextRecertificationAt)})`}
                                </>
                              ) : (
                                '—'
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </>
          ) : null}
        </section>
      )}
    </div>
  );
}
