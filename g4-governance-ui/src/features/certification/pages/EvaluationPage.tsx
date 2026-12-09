import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import {
  Activity,
  ArrowLeft,
  CheckCircle2,
  FileCheck2,
  Play,
  Plus,
  RefreshCw,
  RotateCcw,
  Save,
  Trash2,
  XCircle,
} from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../../../shared/auth/AuthContext';
import { StatusBadge } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type {
  DossierDetail,
  EvaluationItem,
  EvaluationMode,
  EvaluationReport,
  ManualResultsPayload,
  TestSetItem,
} from '../types';
import { describeApiError, formatDateTime } from '../utils/formatters';

interface SubgroupRow {
  group: string;
  sensitivity: string;
  specificity: string;
}

const OPEN_EVAL_STATUSES = new Set(['PLANNED', 'RUNNING', 'COMPLETED']);

function toOptionalUnitFloat(raw: string): number | undefined {
  const trimmed = raw.trim();
  if (!trimmed) return undefined;
  const n = Number(trimmed);
  return Number.isFinite(n) ? n : undefined;
}

function formatRatio(value: unknown): string {
  if (typeof value === 'number') return value.toFixed(4).replace(/0+$/, '').replace(/\.$/, '');
  if (typeof value === 'string') return value;
  return '—';
}

export function EvaluationPage() {
  const { id } = useParams<{ id: string }>();
  const { token } = useAuth();

  const [dossier, setDossier] = useState<DossierDetail | null>(null);
  const [evaluations, setEvaluations] = useState<EvaluationItem[]>([]);
  const [testSets, setTestSets] = useState<TestSetItem[]>([]);
  const [reports, setReports] = useState<Record<string, EvaluationReport>>({});

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  // Create evaluation form
  const [mode, setMode] = useState<EvaluationMode>('MANUAL');
  const [selectedTestSetId, setSelectedTestSetId] = useState('');
  const [creating, setCreating] = useState(false);

  // Option A manual results state (bound to the active MANUAL evaluation)
  const [sensitivity, setSensitivity] = useState('0.91');
  const [specificity, setSpecificity] = useState('0.89');
  const [accuracy, setAccuracy] = useState('0.90');
  const [f1, setF1] = useState('0.88');
  const [biasAttr, setBiasAttr] = useState('sex');
  const [biasMaxGap, setBiasMaxGap] = useState('0.04');
  const [subgroups, setSubgroups] = useState<SubgroupRow[]>([
    { group: 'F', sensitivity: '0.89', specificity: '0.88' },
    { group: 'M', sensitivity: '0.93', specificity: '0.90' },
  ]);
  const [perturbation, setPerturbation] = useState('gaussian_noise_5pct');
  const [robustDrop, setRobustDrop] = useState('0.03');
  const [robustAcc, setRobustAcc] = useState('0.87');
  const [notes, setNotes] = useState('');

  const [savingResultsId, setSavingResultsId] = useState<string | null>(null);
  const [finalizingId, setFinalizingId] = useState<string | null>(null);
  const [retryingId, setRetryingId] = useState<string | null>(null);
  const [loadingReportId, setLoadingReportId] = useState<string | null>(null);

  const load = useCallback(
    async (silent = false) => {
      if (!id || !token) return;
      if (!silent) setLoading(true);
      setError(null);
      try {
        const [d, evals, sets] = await Promise.all([
          s2Api.getDossierDetail(id, token),
          s2Api.listDossierEvaluations(id, token),
          s2Api.listTestSets(true, token),
        ]);
        setDossier(d);
        setEvaluations(evals);
        setTestSets(sets);
        setSelectedTestSetId((prev) => prev || sets[0]?.id || '');

        // Pre-fill manual editor from latest editable MANUAL evaluation if results already saved
        const activeManual = evals.find(
          (ev) => ev.mode === 'MANUAL' && (ev.status === 'PLANNED' || ev.status === 'COMPLETED'),
        );
        if (activeManual?.metrics) {
          const m = activeManual.metrics;
          if (typeof m.sensitivity === 'number') setSensitivity(String(m.sensitivity));
          if (typeof m.specificity === 'number') setSpecificity(String(m.specificity));
          if (typeof m.accuracy === 'number') setAccuracy(String(m.accuracy));
          if (typeof m.f1 === 'number') setF1(String(m.f1));
        }
        if (activeManual?.bias) {
          const b = activeManual.bias;
          if (typeof b.attribute === 'string') setBiasAttr(b.attribute);
          if (typeof b.maxGap === 'number') setBiasMaxGap(String(b.maxGap));
          if (b.groups && typeof b.groups === 'object') {
            const rows: SubgroupRow[] = Object.entries(
              b.groups as Record<string, Record<string, number>>,
            ).map(([group, vals]) => ({
              group,
              sensitivity: vals.sensitivity !== undefined ? String(vals.sensitivity) : '',
              specificity: vals.specificity !== undefined ? String(vals.specificity) : '',
            }));
            if (rows.length > 0) setSubgroups(rows);
          }
        }
        if (activeManual?.robustness) {
          const r = activeManual.robustness;
          if (typeof r.perturbation === 'string') setPerturbation(r.perturbation);
          if (typeof r.drop === 'number') setRobustDrop(String(r.drop));
          if (typeof r.accuracy === 'number') setRobustAcc(String(r.accuracy));
        }
        if (activeManual?.notes) setNotes(activeManual.notes);
      } catch (err) {
        setError(describeApiError(err, "Impossible de charger les évaluations du dossier."));
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [id, token],
  );

  useEffect(() => {
    void load(false);
  }, [load]);

  const hasRunning = useMemo(
    () => evaluations.some((ev) => ev.status === 'RUNNING'),
    [evaluations],
  );

  // Poll automatically while an automated Option B evaluation is RUNNING
  useEffect(() => {
    if (!hasRunning) return;
    const timer = window.setInterval(() => {
      void load(true);
    }, 3000);
    return () => window.clearInterval(timer);
  }, [hasRunning, load]);

  const testSetById = useMemo(() => {
    const map = new Map<string, TestSetItem>();
    for (const ts of testSets) map.set(ts.id, ts);
    return map;
  }, [testSets]);

  const hasOpenEvaluation = useMemo(
    () => evaluations.some((ev) => OPEN_EVAL_STATUSES.has(ev.status)),
    [evaluations],
  );

  async function handleCreateEvaluation(e: FormEvent) {
    e.preventDefault();
    if (!id || !token || !selectedTestSetId) return;
    setActionError(null);
    setActionSuccess(null);
    setCreating(true);
    try {
      const created = await s2Api.createEvaluation(id, { mode, testSetId: selectedTestSetId }, token);
      setActionSuccess(
        created.mode === 'AUTOMATED'
          ? 'Évaluation automatisée lancée en arrière-plan (statut RUNNING).'
          : 'Évaluation manuelle initialisée (statut PLANNED).',
      );
      await load(true);
    } catch (err) {
      setActionError(describeApiError(err, "Impossible de créer l'évaluation."));
    } finally {
      setCreating(false);
    }
  }

  async function handleSaveManualResults(e: FormEvent, evalId: string) {
    e.preventDefault();
    if (!token) return;
    setActionError(null);
    setActionSuccess(null);

    const sens = Number(sensitivity);
    const spec = Number(specificity);
    const gap = Number(biasMaxGap);
    const drop = Number(robustDrop);
    if (
      !Number.isFinite(sens) ||
      !Number.isFinite(spec) ||
      !Number.isFinite(gap) ||
      !Number.isFinite(drop)
    ) {
      setActionError('Veuillez saisir des valeurs numériques valides (entre 0 et 1).');
      return;
    }

    const groups: Record<string, Record<string, number>> = {};
    for (const row of subgroups) {
      const groupName = row.group.trim();
      if (!groupName) continue;
      const entry: Record<string, number> = {};
      const rowSens = toOptionalUnitFloat(row.sensitivity);
      const rowSpec = toOptionalUnitFloat(row.specificity);
      if (rowSens !== undefined) entry.sensitivity = rowSens;
      if (rowSpec !== undefined) entry.specificity = rowSpec;
      groups[groupName] = entry;
    }

    const payload: ManualResultsPayload = {
      metrics: {
        sensitivity: sens,
        specificity: spec,
        ...(toOptionalUnitFloat(accuracy) !== undefined ? { accuracy: toOptionalUnitFloat(accuracy) } : {}),
        ...(toOptionalUnitFloat(f1) !== undefined ? { f1: toOptionalUnitFloat(f1) } : {}),
      },
      bias: {
        attribute: biasAttr.trim(),
        groups,
        maxGap: gap,
      },
      robustness: {
        perturbation: perturbation.trim(),
        drop,
        ...(toOptionalUnitFloat(robustAcc) !== undefined ? { accuracy: toOptionalUnitFloat(robustAcc) } : {}),
      },
      ...(notes.trim() ? { notes: notes.trim() } : {}),
    };

    setSavingResultsId(evalId);
    try {
      await s2Api.enterManualResults(evalId, payload, token);
      setActionSuccess('Résultats manuels enregistrés et seuils calculés.');
      await load(true);
    } catch (err) {
      setActionError(describeApiError(err, "Impossible d'enregistrer les résultats manuels."));
    } finally {
      setSavingResultsId(null);
    }
  }

  async function handleFinalize(evalId: string) {
    if (!token) return;
    setActionError(null);
    setActionSuccess(null);
    setFinalizingId(evalId);
    try {
      await s2Api.finalizeEvaluation(evalId, token);
      setActionSuccess('Évaluation finalisée : le rapport est figé et le dossier passe au statut EVALUATED.');
      await load(true);
    } catch (err) {
      setActionError(describeApiError(err, "Impossible de finaliser l'évaluation."));
    } finally {
      setFinalizingId(null);
    }
  }

  async function handleRetry(evalId: string) {
    if (!token) return;
    setActionError(null);
    setActionSuccess(null);
    setRetryingId(evalId);
    try {
      await s2Api.retryEvaluation(evalId, token);
      setActionSuccess("Nouvelle tentative d'évaluation automatisée lancée.");
      await load(true);
    } catch (err) {
      setActionError(describeApiError(err, "Impossible de relancer l'évaluation."));
    } finally {
      setRetryingId(null);
    }
  }

  async function handleLoadReport(evalId: string) {
    if (!token) return;
    setActionError(null);
    setLoadingReportId(evalId);
    try {
      const report = await s2Api.getEvaluationReport(evalId, token);
      setReports((prev) => ({ ...prev, [evalId]: report }));
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de charger le rapport figé.'));
    } finally {
      setLoadingReportId(null);
    }
  }

  if (loading && !dossier) {
    return (
      <div className="card">
        <div className="empty-state">Chargement de l&apos;espace d&apos;évaluation...</div>
      </div>
    );
  }

  if (error || !dossier) {
    return (
      <div className="stack">
        <Link to="/certification/review" className="btn btn-sm">
          <ArrowLeft size={14} />
          Retour à la file
        </Link>
        <div className="error-banner">{error ?? 'Dossier introuvable.'}</div>
      </div>
    );
  }

  const canCreate = dossier.status === 'IN_EVALUATION' && !hasOpenEvaluation;

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap', marginBottom: '0.35rem' }}>
            <Link to={`/certification/dossiers/${dossier.id}`} className="btn btn-sm">
              <ArrowLeft size={14} />
              Dossier
            </Link>
            <StatusBadge status={dossier.status} />
            <StatusBadge status={dossier.riskClass} />
          </div>
          <h1>Évaluation — {dossier.aiName}</h1>
          <p className="page-subtitle">
            <code>{dossier.aiId}</code> · v{dossier.aiVersion} · {dossier.organization}
          </p>
        </div>

        <button type="button" className="btn" onClick={() => void load(false)} disabled={loading}>
          <RefreshCw size={15} />
          Actualiser
        </button>
      </div>

      {hasRunning && (
        <div className="info-banner" style={{ marginBottom: 0 }}>
          <Activity size={15} style={{ verticalAlign: 'text-bottom', marginRight: 6 }} />
          Une évaluation automatisée (Option B) est en cours d&apos;exécution. Actualisation automatique active…
        </div>
      )}

      {actionError && <div className="error-banner" style={{ marginBottom: 0 }}>{actionError}</div>}
      {actionSuccess && <div className="success-banner" style={{ marginBottom: 0 }}>{actionSuccess}</div>}

      {/* Create evaluation */}
      <section className="card stack">
        <h2 style={{ fontSize: '1.05rem' }}>Lancer une évaluation sur jeu scellé</h2>

        {!canCreate ? (
          <p className="page-subtitle" style={{ marginTop: 0 }}>
            {hasOpenEvaluation
              ? 'Une évaluation est déjà ouverte pour ce dossier. Finalisez-la ou consultez son avancement ci-dessous.'
              : `Le dossier doit être au statut IN_EVALUATION pour lancer une évaluation (statut actuel : ${dossier.status}).`}
          </p>
        ) : testSets.length === 0 ? (
          <div className="warning-banner" style={{ marginBottom: 0 }}>
            Aucun jeu de test scellé actif n&apos;est disponible.{' '}
            <Link to="/certification/test-sets">Déposez d&apos;abord un jeu scellé</Link>.
          </div>
        ) : (
          <form className="stack" onSubmit={handleCreateEvaluation}>
            <div className="grid-2">
              <div className="field">
                <label htmlFor="eval-testset">Jeu de test scellé actif</label>
                <select
                  id="eval-testset"
                  className="select-input"
                  value={selectedTestSetId}
                  onChange={(e) => setSelectedTestSetId(e.target.value)}
                  required
                >
                  {testSets.map((ts) => (
                    <option key={ts.id} value={ts.id}>
                      {ts.name} ({ts.taskType}, {ts.recordCount} éch.)
                    </option>
                  ))}
                </select>
              </div>

              <div className="field">
                <label htmlFor="eval-mode">Mode d&apos;évaluation</label>
                <select
                  id="eval-mode"
                  className="select-input"
                  value={mode}
                  onChange={(e) => setMode(e.target.value as EvaluationMode)}
                >
                  <option value="MANUAL">Option A — Saisie manuelle (MANUAL)</option>
                  <option value="AUTOMATED">Option B — Exécution automatisée (AUTOMATED)</option>
                </select>
              </div>
            </div>

            {mode === 'AUTOMATED' && !dossier.predictionEndpointUrl && (
              <div className="warning-banner" style={{ marginBottom: 0 }}>
                Le chercheur n&apos;a pas encore enregistré d&apos;endpoint de prédiction sur ce dossier : le lancement en
                mode <code>AUTOMATED</code> sera refusé tant qu&apos;aucune URL n&apos;est configurée.
              </div>
            )}

            {mode === 'AUTOMATED' && dossier.predictionEndpointUrl && (
              <div className="info-banner" style={{ marginBottom: 0 }}>
                Endpoint cible : <code>{dossier.predictionEndpointUrl}</code>
              </div>
            )}

            <div>
              <button
                type="submit"
                className="btn btn-primary"
                disabled={creating || !selectedTestSetId}
              >
                <Play size={15} />
                {creating ? 'Lancement...' : "Créer l'évaluation"}
              </button>
            </div>
          </form>
        )}
      </section>

      {/* Evaluations list */}
      {evaluations.length === 0 ? (
        <section className="card">
          <div className="empty-state">Aucune évaluation lancée pour ce dossier.</div>
        </section>
      ) : (
        evaluations.map((ev) => {
          const ts = testSetById.get(ev.testSetId);
          const canEnterManual =
            ev.mode === 'MANUAL' && (ev.status === 'PLANNED' || ev.status === 'COMPLETED');
          const report = reports[ev.id];

          return (
            <section key={ev.id} className="card stack">
              <div className="page-header" style={{ marginBottom: 0 }}>
                <div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                    <StatusBadge status={ev.status} />
                    <span className="badge badge-neutral">{ev.mode}</span>
                    {ev.allThresholdsMet !== null && (
                      <span className={`badge ${ev.allThresholdsMet ? 'badge-success' : 'badge-warning'}`}>
                        {ev.allThresholdsMet ? 'Seuils atteints' : 'Seuils partiels'}
                      </span>
                    )}
                  </div>
                  <h2 style={{ fontSize: '1.05rem', marginTop: '0.35rem' }}>
                    {ts ? ts.name : `Jeu ${ev.testSetId}`}
                  </h2>
                  <p className="page-subtitle">
                    Démarrée le {formatDateTime(ev.startedAt)}
                    {ev.completedAt ? ` · Calculée le ${formatDateTime(ev.completedAt)}` : ''}
                    {ev.finalizedAt ? ` · Finalisée le ${formatDateTime(ev.finalizedAt)}` : ''}
                  </p>
                </div>

                <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
                  {ev.status === 'COMPLETED' && (
                    <button
                      type="button"
                      className="btn btn-primary"
                      disabled={finalizingId === ev.id}
                      onClick={() => void handleFinalize(ev.id)}
                    >
                      <FileCheck2 size={15} />
                      {finalizingId === ev.id ? 'Finalisation...' : 'Finaliser le rapport'}
                    </button>
                  )}

                  {ev.mode === 'AUTOMATED' && ev.status === 'FAILED' && (
                    <button
                      type="button"
                      className="btn btn-primary"
                      disabled={retryingId === ev.id}
                      onClick={() => void handleRetry(ev.id)}
                    >
                      <RotateCcw size={15} />
                      {retryingId === ev.id ? 'Relance...' : 'Relancer l’évaluation'}
                    </button>
                  )}

                  {ev.status === 'FINALIZED' && !report && (
                    <button
                      type="button"
                      className="btn"
                      disabled={loadingReportId === ev.id}
                      onClick={() => void handleLoadReport(ev.id)}
                    >
                      {loadingReportId === ev.id ? 'Chargement...' : 'Afficher le rapport figé'}
                    </button>
                  )}
                </div>
              </div>

              {ev.errorMessage && (
                <div className="error-banner" style={{ marginBottom: 0 }}>
                  Erreur d&apos;exécution : {ev.errorMessage}
                </div>
              )}

              {/* Results & threshold checks */}
              {ev.thresholdChecks && ev.thresholdChecks.length > 0 && (
                <div className="stack" style={{ gap: '0.5rem' }}>
                  <h3 style={{ fontSize: '0.95rem' }}>Indicateurs de seuils ({ev.riskClass})</h3>
                  <div className="table-wrap">
                    <table className="table">
                      <thead>
                        <tr>
                          <th>Critère</th>
                          <th>Seuil configuré</th>
                          <th>Valeur mesurée</th>
                          <th>Indicateur</th>
                        </tr>
                      </thead>
                      <tbody>
                        {ev.thresholdChecks.map((check) => (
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
                </div>
              )}

              {/* Option A manual form */}
              {canEnterManual && (
                <form
                  className="stack"
                  style={{ borderTop: '1px solid var(--border)', paddingTop: '1rem' }}
                  onSubmit={(e) => void handleSaveManualResults(e, ev.id)}
                >
                  <h3 style={{ fontSize: '0.95rem' }}>Saisie manuelle des résultats (Option A)</h3>

                  <div className="grid-3">
                    <div className="field">
                      <label htmlFor={`sens-${ev.id}`}>Sensibilité (0..1) *</label>
                      <input
                        id={`sens-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={sensitivity}
                        onChange={(e) => setSensitivity(e.target.value)}
                        required
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`spec-${ev.id}`}>Spécificité (0..1) *</label>
                      <input
                        id={`spec-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={specificity}
                        onChange={(e) => setSpecificity(e.target.value)}
                        required
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`acc-${ev.id}`}>Accuracy (0..1)</label>
                      <input
                        id={`acc-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={accuracy}
                        onChange={(e) => setAccuracy(e.target.value)}
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`f1-${ev.id}`}>Score F1 (0..1)</label>
                      <input
                        id={`f1-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={f1}
                        onChange={(e) => setF1(e.target.value)}
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`bias-attr-${ev.id}`}>Attribut de biais *</label>
                      <input
                        id={`bias-attr-${ev.id}`}
                        type="text"
                        className="text-input"
                        value={biasAttr}
                        onChange={(e) => setBiasAttr(e.target.value)}
                        required
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`bias-gap-${ev.id}`}>Écart maximal maxGap (0..1) *</label>
                      <input
                        id={`bias-gap-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={biasMaxGap}
                        onChange={(e) => setBiasMaxGap(e.target.value)}
                        required
                      />
                    </div>
                  </div>

                  {/* Subgroup rows */}
                  <div className="stack" style={{ gap: '0.5rem' }}>
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                      <span style={{ fontSize: '0.84rem', fontWeight: 600, color: 'var(--text-muted)' }}>
                        Sous-groupes (biais)
                      </span>
                      <button
                        type="button"
                        className="btn btn-sm"
                        onClick={() =>
                          setSubgroups((rows) => [...rows, { group: '', sensitivity: '', specificity: '' }])
                        }
                      >
                        <Plus size={13} />
                        Ajouter sous-groupe
                      </button>
                    </div>
                    {subgroups.map((row, idx) => (
                      <div key={idx} style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
                        <input
                          type="text"
                          className="text-input"
                          placeholder="Groupe (ex. F)"
                          value={row.group}
                          onChange={(e) =>
                            setSubgroups((rows) =>
                              rows.map((r, i) => (i === idx ? { ...r, group: e.target.value } : r)),
                            )
                          }
                          style={{ width: 130 }}
                        />
                        <input
                          type="number"
                          step="0.001"
                          min="0"
                          max="1"
                          className="text-input"
                          placeholder="Sensibilité"
                          value={row.sensitivity}
                          onChange={(e) =>
                            setSubgroups((rows) =>
                              rows.map((r, i) => (i === idx ? { ...r, sensitivity: e.target.value } : r)),
                            )
                          }
                          style={{ width: 130 }}
                        />
                        <input
                          type="number"
                          step="0.001"
                          min="0"
                          max="1"
                          className="text-input"
                          placeholder="Spécificité"
                          value={row.specificity}
                          onChange={(e) =>
                            setSubgroups((rows) =>
                              rows.map((r, i) => (i === idx ? { ...r, specificity: e.target.value } : r)),
                            )
                          }
                          style={{ width: 130 }}
                        />
                        {subgroups.length > 1 && (
                          <button
                            type="button"
                            className="btn btn-sm btn-danger"
                            aria-label={`Supprimer sous-groupe ${idx + 1}`}
                            onClick={() => setSubgroups((rows) => rows.filter((_, i) => i !== idx))}
                          >
                            <Trash2 size={13} />
                          </button>
                        )}
                      </div>
                    ))}
                  </div>

                  <div className="grid-3">
                    <div className="field">
                      <label htmlFor={`pert-${ev.id}`}>Perturbation robustesse *</label>
                      <input
                        id={`pert-${ev.id}`}
                        type="text"
                        className="text-input"
                        value={perturbation}
                        onChange={(e) => setPerturbation(e.target.value)}
                        required
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`drop-${ev.id}`}>Baisse maximale drop (0..1) *</label>
                      <input
                        id={`drop-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={robustDrop}
                        onChange={(e) => setRobustDrop(e.target.value)}
                        required
                      />
                    </div>
                    <div className="field">
                      <label htmlFor={`racc-${ev.id}`}>Accuracy perturbée (0..1)</label>
                      <input
                        id={`racc-${ev.id}`}
                        type="number"
                        step="0.001"
                        min="0"
                        max="1"
                        className="text-input"
                        value={robustAcc}
                        onChange={(e) => setRobustAcc(e.target.value)}
                      />
                    </div>
                  </div>

                  <div className="field">
                    <label htmlFor={`notes-${ev.id}`}>Notes d&apos;évaluation</label>
                    <textarea
                      id={`notes-${ev.id}`}
                      className="textarea-input"
                      placeholder="Observations cliniques ou méthodologiques..."
                      value={notes}
                      onChange={(e) => setNotes(e.target.value)}
                    />
                  </div>

                  <div>
                    <button
                      type="submit"
                      className="btn btn-primary"
                      disabled={savingResultsId === ev.id}
                    >
                      <Save size={15} />
                      {savingResultsId === ev.id ? 'Enregistrement...' : 'Enregistrer les résultats'}
                    </button>
                  </div>
                </form>
              )}

              {/* Read-only frozen report */}
              {report && (
                <div
                  className="stack"
                  style={{
                    borderTop: '1px solid var(--border)',
                    paddingTop: '1rem',
                    background: 'var(--mint-soft)',
                    padding: '1rem',
                    borderRadius: 'var(--radius-md)',
                  }}
                >
                  <h3 style={{ fontSize: '0.98rem' }}>Rapport d&apos;évaluation figé</h3>
                  <div className="kv-list">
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
                      <div className="kv-label">Jeu scellé</div>
                      <div className="kv-value">
                        {report.testSet.name} ({report.testSet.recordCount} éch.)
                      </div>
                    </div>
                    <div>
                      <div className="kv-label">Sensibilité / Spécificité</div>
                      <div className="kv-value">
                        {formatRatio(report.metrics.sensitivity)} / {formatRatio(report.metrics.specificity)}
                      </div>
                    </div>
                  </div>
                  <p style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>{report.note}</p>
                </div>
              )}
            </section>
          );
        })
      )}
    </div>
  );
}
