import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { ClipboardCheck, RefreshCw, Search } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../../../shared/auth/AuthContext';
import { StatusBadge, statusLabel } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type { DossierStatus, DossierSummary, PageResponse, RiskClass } from '../types';
import { describeApiError, formatDateTime } from '../utils/formatters';
import { nextAction } from '../utils/workflow';

const PAGE_SIZE = 10;

const DOSSIER_STATUSES: DossierStatus[] = [
  'SUBMITTED',
  'UNDER_REVIEW',
  'COMPLEMENT_REQUESTED',
  'IN_EVALUATION',
  'EVALUATED',
  'CERTIFIED',
  'REJECTED',
  'WITHDRAWN',
  'EXPIRED',
  'DRAFT',
];

export function EvaluatorQueuePage() {
  const { token, user } = useAuth();
  const navigate = useNavigate();

  const [status, setStatus] = useState<DossierStatus | ''>('SUBMITTED');
  const [riskClass, setRiskClass] = useState<RiskClass | ''>('');
  const [assignedInput, setAssignedInput] = useState('');
  const [appliedAssigned, setAppliedAssigned] = useState('');
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PageResponse<DossierSummary> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!token) return;
    setLoading(true);
    setError(null);
    try {
      const res = await s2Api.listStaffDossiers(
        {
          status,
          riskClass,
          assignedTo: appliedAssigned,
          page,
          size: PAGE_SIZE,
        },
        token,
      );
      setData(res);
    } catch (err) {
      setError(describeApiError(err, "Impossible de charger la file d'instruction."));
    } finally {
      setLoading(false);
    }
  }, [token, status, riskClass, appliedAssigned, page]);

  useEffect(() => {
    void load();
  }, [load]);

  function handleFilterSubmit(e: FormEvent) {
    e.preventDefault();
    setPage(0);
    setAppliedAssigned(assignedInput.trim());
  }

  function applyQuickMine() {
    if (!user?.uid) return;
    setPage(0);
    setStatus('');
    setAssignedInput(user.uid);
    setAppliedAssigned(user.uid);
  }

  function handleReset() {
    setStatus('');
    setRiskClass('');
    setAssignedInput('');
    setAppliedAssigned('');
    setPage(0);
  }

  const items = data?.content ?? [];
  const total = data?.totalElements ?? 0;
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>Dossiers à instruire</h1>
          <p className="page-subtitle">
            Prenez en charge les nouveaux dossiers, vérifiez leur recevabilité puis lancez l&apos;évaluation. Les
            lignes surlignées attendent une action de votre part.
          </p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          {user?.uid && (
            <button type="button" className="btn" onClick={applyQuickMine}>
              <ClipboardCheck size={15} />
              Mes dossiers assignés
            </button>
          )}
          <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
            <RefreshCw size={15} />
            Actualiser
          </button>
        </div>
      </div>

      <section className="card">
        <form className="toolbar" onSubmit={handleFilterSubmit}>
          <div className="field">
            <label htmlFor="eval-status">Statut</label>
            <select
              id="eval-status"
              className="select-input"
              value={status}
              onChange={(e) => {
                setPage(0);
                setStatus(e.target.value as DossierStatus | '');
              }}
            >
              <option value="">Tous</option>
              {DOSSIER_STATUSES.map((s) => (
                <option key={s} value={s}>
                  {statusLabel(s)}
                </option>
              ))}
            </select>
          </div>

          <div className="field">
            <label htmlFor="eval-risk">Classe de risque</label>
            <select
              id="eval-risk"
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

          <div className="field" style={{ flex: '1 1 220px' }}>
            <label htmlFor="eval-assigned">Évaluateur attribué (identifiant)</label>
            <input
              id="eval-assigned"
              type="text"
              className="text-input"
              placeholder="Ex. u-eval-01"
              value={assignedInput}
              onChange={(e) => setAssignedInput(e.target.value)}
            />
          </div>

          <button type="submit" className="btn btn-primary">
            <Search size={15} />
            Filtrer
          </button>

          {(status || riskClass || appliedAssigned) && (
            <button type="button" className="btn" onClick={handleReset}>
              Tout afficher
            </button>
          )}
        </form>

        {error && <div className="error-banner">{error}</div>}

        {loading && !data ? (
          <div className="empty-state">Chargement de la file d&apos;instruction...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">Aucun dossier ne correspond aux filtres sélectionnés.</div>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Système d&apos;IA</th>
                    <th>Statut</th>
                    <th>Prochaine étape</th>
                    <th>Risque</th>
                    <th>Évaluateur</th>
                    <th>Soumis le</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((dossier) => {
                    const next = nextAction(dossier.status, 'evaluator');
                    const isMine = dossier.assignedEvaluatorUid === user?.uid;
                    const forMe = next.yourTurn && (dossier.status === 'SUBMITTED' || isMine);
                    return (
                      <tr
                        key={dossier.id}
                        className={forMe ? 'clickable-row row-attention' : 'clickable-row'}
                        onClick={() => navigate(`/certification/dossiers/${dossier.id}`)}
                      >
                        <td>
                          <strong>{dossier.aiName}</strong>
                          <div className="cell-sub">
                            {dossier.organization} ·{' '}
                            {dossier.type === 'RECERTIFICATION' ? 'Recertification' : 'Première certification'}
                          </div>
                        </td>
                        <td>
                          <StatusBadge status={dossier.status} />
                        </td>
                        <td>
                          <span className={forMe ? 'next-inline next-inline-you' : 'next-inline'}>{next.short}</span>
                        </td>
                        <td>
                          <StatusBadge status={dossier.riskClass} />
                        </td>
                        <td>
                          {dossier.assignedEvaluatorUid ? (
                            isMine ? (
                              <strong>Vous</strong>
                            ) : (
                              <code>{dossier.assignedEvaluatorUid}</code>
                            )
                          ) : (
                            <span className="cell-sub">Non attribué</span>
                          )}
                        </td>
                        <td>{formatDateTime(dossier.submittedAt)}</td>
                        <td>
                          <div style={{ display: 'flex', gap: '0.4rem' }} onClick={(e) => e.stopPropagation()}>
                            {dossier.status === 'IN_EVALUATION' || dossier.status === 'EVALUATED' ? (
                              <Link
                                to={`/certification/dossiers/${dossier.id}/evaluation`}
                                className="btn btn-sm btn-primary"
                              >
                                Évaluation
                              </Link>
                            ) : (
                              <Link
                                to={`/certification/dossiers/${dossier.id}`}
                                className={forMe ? 'btn btn-sm btn-primary' : 'btn btn-sm'}
                              >
                                Instruire
                              </Link>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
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
    </div>
  );
}
