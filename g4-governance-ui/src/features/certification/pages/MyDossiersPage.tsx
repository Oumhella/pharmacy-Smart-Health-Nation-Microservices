import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { FolderPlus, RefreshCw } from 'lucide-react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { useAuth } from '../../../shared/auth/AuthContext';
import { StatusBadge } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type { DossierStatus, DossierSummary, PageResponse } from '../types';
import { describeApiError, formatDateTime } from '../utils/formatters';
import { nextAction } from '../utils/workflow';

const PAGE_SIZE = 10;

type FilterKey = 'all' | 'todo' | 'progress' | 'closed';

const FILTERS: { key: FilterKey; label: string; statuses?: DossierStatus[] }[] = [
  { key: 'all', label: 'Tous' },
  { key: 'todo', label: 'À traiter', statuses: ['DRAFT', 'COMPLEMENT_REQUESTED'] },
  { key: 'progress', label: 'En cours', statuses: ['SUBMITTED', 'UNDER_REVIEW', 'IN_EVALUATION', 'EVALUATED'] },
  { key: 'closed', label: 'Terminés', statuses: ['CERTIFIED', 'REJECTED', 'WITHDRAWN', 'EXPIRED'] },
];

export function MyDossiersPage() {
  const { token } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  const [aiId, setAiId] = useState(() => searchParams.get('aiId') ?? '');
  const [opening, setOpening] = useState(false);
  const [openError, setOpenError] = useState<string | null>(null);

  const location = useLocation();
  const [filter, setFilter] = useState<FilterKey>('all');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<DossierSummary> | null>(null);
  const [loading, setLoading] = useState(true);
  const [listError, setListError] = useState<string | null>(null);

  useEffect(() => {
    const paramAiId = searchParams.get('aiId');
    if (paramAiId) {
      setAiId(paramAiId);
    }
  }, [searchParams]);

  const load = useCallback(async () => {
    if (!token) return;
    setLoading(true);
    setListError(null);
    try {
      const res = await s2Api.listMyDossiers(token, page, PAGE_SIZE);
      setData(res);
    } catch (err) {
      setListError(describeApiError(err, 'Impossible de charger vos dossiers.'));
    } finally {
      setLoading(false);
    }
  }, [token, page]);

  useEffect(() => {
    void load();
  }, [load]);

  async function handleOpenDossier(e: FormEvent) {
    e.preventDefault();
    if (!token || !aiId.trim()) return;
    setOpening(true);
    setOpenError(null);
    try {
      const created = await s2Api.openDossier(aiId, token);
      navigate(`/certification/dossiers/${created.id}`);
    } catch (err) {
      setOpenError(describeApiError(err, "Impossible d'ouvrir le dossier de certification."));
    } finally {
      setOpening(false);
    }
  }

  const items = data?.content ?? [];
  const total = data?.totalElements ?? 0;
  const matches = (key: FilterKey, status: DossierStatus) =>
    key === 'all' || FILTERS.find((f) => f.key === key)?.statuses?.includes(status);
  const countFor = (key: FilterKey) => items.filter((d) => matches(key, d.status)).length;
  const visibleItems = items.filter((d) => matches(filter, d.status));
  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <h1>Mes dossiers de certification</h1>
          <p className="page-subtitle">
            Ouvrez un nouveau dossier à partir d&apos;un système d&apos;IA déclaré dans le registre AI-GRC, ou reprenez vos demandes en cours.
          </p>
        </div>
        <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
          <RefreshCw size={15} />
          Actualiser
        </button>
      </div>

      <section className="card" id="nouveau">
        <h2 style={{ marginBottom: '0.25rem' }}>Ouvrir un nouveau dossier</h2>
        <p className="page-subtitle" style={{ marginTop: 0, marginBottom: '0.85rem' }}>
          Le système d&apos;IA doit d&apos;abord être déclaré dans le registre AI-GRC. Les informations (nom, version,
          classe de risque) sont reprises automatiquement.
        </p>
        <form className="toolbar" style={{ marginBottom: openError ? '0.75rem' : 0 }} onSubmit={handleOpenDossier}>
          <div className="field" style={{ flex: '1 1 280px' }}>
            <label htmlFor="open-ai-id">Identifiant du système d&apos;IA</label>
            <input
              id="open-ai-id"
              type="text"
              className="text-input"
              placeholder="Ex. ai-7f3a21"
              value={aiId}
              onChange={(e) => setAiId(e.target.value)}
              autoFocus={location.hash === '#nouveau'}
              required
            />
          </div>
          <button type="submit" className="btn btn-primary" disabled={opening || !aiId.trim()}>
            <FolderPlus size={15} />
            {opening ? 'Ouverture...' : 'Ouvrir le dossier'}
          </button>
        </form>
        {openError && <div className="error-banner" style={{ marginBottom: 0 }}>{openError}</div>}
      </section>

      <section className="card">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem', marginBottom: '0.9rem' }}>
          <h2>Mes dossiers</h2>
          <div className="segmented" role="tablist" aria-label="Filtrer les dossiers">
            {FILTERS.map((f) => (
              <button
                key={f.key}
                type="button"
                role="tab"
                aria-selected={filter === f.key}
                className={filter === f.key ? 'segmented-item active' : 'segmented-item'}
                onClick={() => setFilter(f.key)}
              >
                {f.label}
                <span className="segmented-count">{countFor(f.key)}</span>
              </button>
            ))}
          </div>
        </div>

        {listError && <div className="error-banner">{listError}</div>}

        {loading && !data ? (
          <div className="empty-state">Chargement de vos dossiers...</div>
        ) : items.length === 0 ? (
          <div className="empty-state">
            Vous n&apos;avez encore aucun dossier de certification.
            <br />
            Saisissez l&apos;identifiant de votre système d&apos;IA ci-dessus pour commencer.
          </div>
        ) : visibleItems.length === 0 ? (
          <div className="empty-state">Aucun dossier dans cette catégorie.</div>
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
                    <th>Mis à jour</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {visibleItems.map((dossier) => {
                    const next = nextAction(dossier.status, 'researcher');
                    return (
                      <tr
                        key={dossier.id}
                        className={next.yourTurn ? 'clickable-row row-attention' : 'clickable-row'}
                        onClick={() => navigate(`/certification/dossiers/${dossier.id}`)}
                      >
                        <td>
                          <strong>{dossier.aiName}</strong>
                          <div className="cell-sub">
                            {dossier.organization} · {dossier.type === 'RECERTIFICATION' ? 'Recertification' : 'Première certification'}
                          </div>
                        </td>
                        <td>
                          <StatusBadge status={dossier.status} />
                        </td>
                        <td>
                          <span className={next.yourTurn ? 'next-inline next-inline-you' : 'next-inline'}>
                            {next.short}
                          </span>
                        </td>
                        <td>
                          <StatusBadge status={dossier.riskClass} />
                        </td>
                        <td>{formatDateTime(dossier.updatedAt)}</td>
                        <td>
                          <Link
                            to={`/certification/dossiers/${dossier.id}`}
                            className={next.yourTurn ? 'btn btn-sm btn-primary' : 'btn btn-sm'}
                            onClick={(e) => e.stopPropagation()}
                          >
                            {next.yourTurn ? 'Continuer' : 'Consulter'}
                          </Link>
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
