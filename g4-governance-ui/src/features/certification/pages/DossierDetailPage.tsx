import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  CircleDashed,
  ClipboardCheck,
  Download,
  Globe,
  MessageSquarePlus,
  RefreshCw,
  Send,
  ShieldCheck,
  Trash2,
  Upload,
  XCircle,
} from 'lucide-react';
import { Link, useParams } from 'react-router-dom';
import { useAuth } from '../../../shared/auth/AuthContext';
import { ROLES } from '../../../shared/auth/jwt';
import { StatusBadge, statusLabel } from '../../../shared/layout/StatusBadge';
import { NextStepPanel, ProcessSteps } from '../components/ProcessSteps';
import { nextAction, type Perspective } from '../utils/workflow';
import { s2Api } from '../api/s2Api';
import {
  DOC_TYPE_LABELS,
  requiredDocTypesForRisk,
  type DocType,
  type DossierDetail,
} from '../types';
import { describeApiError, formatBytes, formatDate, formatDateTime } from '../utils/formatters';

const TERMINAL_STATUSES = new Set(['CERTIFIED', 'REJECTED', 'WITHDRAWN', 'EXPIRED']);
const EDITABLE_STATUSES = new Set(['DRAFT', 'COMPLEMENT_REQUESTED']);
const WITHDRAWABLE_STATUSES = new Set(['DRAFT', 'SUBMITTED', 'COMPLEMENT_REQUESTED']);

/** "DOSSIER_SUBMITTED" → "Dossier submitted" style labels for the history list. */
function humanizeAction(action: string): string {
  const known: Record<string, string> = {
    OPENED: 'Dossier ouvert',
    DOSSIER_OPENED: 'Dossier ouvert',
    SUBMITTED: 'Dossier soumis',
    DOSSIER_SUBMITTED: 'Dossier soumis',
    CLAIMED: 'Pris en charge par l’agence',
    DOSSIER_CLAIMED: 'Pris en charge par l’agence',
    COMPLEMENT_REQUESTED: 'Complément demandé',
    ACCEPTED: 'Accepté pour évaluation',
    DOSSIER_ACCEPTED: 'Accepté pour évaluation',
    WITHDRAWN: 'Dossier retiré',
    DOSSIER_WITHDRAWN: 'Dossier retiré',
    EVALUATION_FINALIZED: 'Évaluation finalisée',
    DECISION_RECORDED: 'Décision du comité enregistrée',
    EXPIRED: 'Dossier expiré',
  };
  const key = action.toUpperCase();
  if (known[key]) return known[key];
  const words = action.replace(/[_.-]+/g, ' ').toLowerCase().trim();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function scrollToTop() {
  try {
    window.scrollTo({ top: 0, behavior: 'smooth' });
  } catch {
    /* not available (tests) */
  }
}

export function DossierDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { token, hasAnyRole } = useAuth();

  const isResearcher = hasAnyRole(ROLES.CHERCHEUR);
  const isEvaluator = hasAnyRole(ROLES.AGENT_AGENCE);
  const isCommittee = hasAnyRole(ROLES.MEMBRE_COMITE_CERT);
  const backTo = isResearcher
    ? '/certification/dossiers/mine'
    : isEvaluator
      ? '/certification/review'
      : '/certification/decisions';

  const [dossier, setDossier] = useState<DossierDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  // Document upload
  const [docType, setDocType] = useState<DocType>('TECHNICAL_DOC');
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [fileInputKey, setFileInputKey] = useState(0);
  const [uploading, setUploading] = useState(false);
  const [busyDocId, setBusyDocId] = useState<string | null>(null);

  // Submit / Withdraw
  const [complementAnswer, setComplementAnswer] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [confirmWithdraw, setConfirmWithdraw] = useState(false);
  const [withdrawing, setWithdrawing] = useState(false);

  // Prediction endpoint (Option B)
  const [endpointUrl, setEndpointUrl] = useState('');
  const [endpointApiKey, setEndpointApiKey] = useState('');
  const [savingEndpoint, setSavingEndpoint] = useState(false);

  // Evaluator review actions (Phase 3)
  const [claiming, setClaiming] = useState(false);
  const [complementMessage, setComplementMessage] = useState('');
  const [requestingComplement, setRequestingComplement] = useState(false);
  const [accepting, setAccepting] = useState(false);

  const load = useCallback(async () => {
    if (!id || !token) return;
    setLoading(true);
    setError(null);
    try {
      const detail = await s2Api.getDossierDetail(id, token);
      setDossier(detail);
      setEndpointUrl(detail.predictionEndpointUrl ?? '');
    } catch (err) {
      setError(describeApiError(err, 'Impossible de charger ce dossier.'));
    } finally {
      setLoading(false);
    }
  }, [id, token]);

  useEffect(() => {
    void load();
  }, [load]);

  // Bring the confirmation or error message into view after each action.
  useEffect(() => {
    if (actionSuccess || actionError) scrollToTop();
  }, [actionSuccess, actionError]);

  const presentDocTypes = useMemo(() => {
    if (!dossier) return new Set<DocType>();
    return new Set(dossier.documents.map((doc) => doc.docType));
  }, [dossier]);

  const requiredDocTypes = useMemo(
    () => (dossier ? requiredDocTypesForRisk(dossier.riskClass) : []),
    [dossier],
  );

  const missingDocTypes = useMemo(
    () => requiredDocTypes.filter((type) => !presentDocTypes.has(type)),
    [requiredDocTypes, presentDocTypes],
  );

  const openComplement = useMemo(
    () => dossier?.complementRequests.find((req) => req.answeredAt === null) ?? null,
    [dossier],
  );

  function clearBanners() {
    setActionError(null);
    setActionSuccess(null);
  }

  async function handleUpload(e: FormEvent) {
    e.preventDefault();
    if (!id || !token || !selectedFile) return;
    clearBanners();
    setUploading(true);
    try {
      await s2Api.uploadDocument(id, selectedFile, docType, token);
      setSelectedFile(null);
      setFileInputKey((k) => k + 1);
      setActionSuccess(`Pièce « ${selectedFile.name} » ajoutée au dossier.`);
      await load();
    } catch (err) {
      setActionError(describeApiError(err, "Échec du téléversement de la pièce."));
    } finally {
      setUploading(false);
    }
  }

  async function handleDownload(docId: string, fallbackName: string) {
    if (!id || !token) return;
    clearBanners();
    setBusyDocId(docId);
    try {
      const { blob, fileName } = await s2Api.downloadDocument(id, docId, token);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = fileName ?? fallbackName;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de télécharger ce document.'));
    } finally {
      setBusyDocId(null);
    }
  }

  async function handleDeleteDocument(docId: string, fileName: string) {
    if (!id || !token) return;
    clearBanners();
    setBusyDocId(docId);
    try {
      await s2Api.deleteDocument(id, docId, token);
      setActionSuccess(`Pièce « ${fileName} » supprimée.`);
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de supprimer ce document.'));
    } finally {
      setBusyDocId(null);
    }
  }

  async function handleSubmitDossier() {
    if (!id || !token || !dossier) return;
    clearBanners();
    setSubmitting(true);
    try {
      await s2Api.submitDossier(
        id,
        token,
        dossier.status === 'COMPLEMENT_REQUESTED' ? complementAnswer : undefined,
      );
      setComplementAnswer('');
      setActionSuccess('Dossier soumis pour instruction.');
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Échec de la soumission du dossier.'));
    } finally {
      setSubmitting(false);
    }
  }

  async function handleWithdrawDossier() {
    if (!id || !token) return;
    clearBanners();
    setWithdrawing(true);
    try {
      await s2Api.withdrawDossier(id, token);
      setConfirmWithdraw(false);
      setActionSuccess('Dossier retiré.');
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de retirer ce dossier.'));
    } finally {
      setWithdrawing(false);
    }
  }

  async function handleSaveEndpoint(e: FormEvent) {
    e.preventDefault();
    if (!id || !token || !endpointUrl.trim()) return;
    clearBanners();
    setSavingEndpoint(true);
    try {
      const saved = await s2Api.registerPredictionEndpoint(
        id,
        { url: endpointUrl, apiKey: endpointApiKey },
        token,
      );
      setEndpointApiKey('');
      setActionSuccess(
        `Endpoint enregistré : ${saved.url}${saved.apiKeyConfigured ? ' (clé API configurée)' : ''}.`,
      );
      await load();
    } catch (err) {
      setActionError(describeApiError(err, "Impossible d'enregistrer l'endpoint de prédiction."));
    } finally {
      setSavingEndpoint(false);
    }
  }

  async function handleClaimDossier() {
    if (!id || !token) return;
    clearBanners();
    setClaiming(true);
    try {
      await s2Api.claimDossier(id, token);
      setActionSuccess('Dossier pris en charge. Le système d’IA a été vérifié dans le registre AI-GRC.');
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de prendre en charge ce dossier.'));
    } finally {
      setClaiming(false);
    }
  }

  async function handleRequestComplement(e: FormEvent) {
    e.preventDefault();
    if (!id || !token || !complementMessage.trim()) return;
    clearBanners();
    setRequestingComplement(true);
    try {
      const created = await s2Api.requestComplement(id, complementMessage, token);
      setComplementMessage('');
      setActionSuccess(`Demande de complément (tour #${created.round}) envoyée au chercheur.`);
      await load();
    } catch (err) {
      setActionError(describeApiError(err, 'Impossible de demander un complément.'));
    } finally {
      setRequestingComplement(false);
    }
  }

  async function handleAcceptForEvaluation() {
    if (!id || !token) return;
    clearBanners();
    setAccepting(true);
    try {
      await s2Api.acceptDossier(id, token);
      setActionSuccess('Dossier accepté : il est prêt pour l’évaluation.');
      await load();
    } catch (err) {
      setActionError(describeApiError(err, "Impossible d'accepter le dossier pour évaluation."));
    } finally {
      setAccepting(false);
    }
  }

  if (loading && !dossier) {
    return (
      <div className="card">
        <div className="empty-state">Chargement du dossier...</div>
      </div>
    );
  }

  if (error || !dossier) {
    return (
      <div className="stack">
        <Link to={backTo} className="back-link">
          <ArrowLeft size={14} />
          Retour à la liste
        </Link>
        <div className="error-banner">{error ?? 'Dossier introuvable.'}</div>
      </div>
    );
  }

  const isEditable = EDITABLE_STATUSES.has(dossier.status);
  const isWithdrawable = WITHDRAWABLE_STATUSES.has(dossier.status);
  const isTerminal = TERMINAL_STATUSES.has(dossier.status);
  const canEditAsResearcher = isResearcher && isEditable;

  const perspective: Perspective = isResearcher
    ? 'researcher'
    : isCommittee && (dossier.status === 'EVALUATED' || !isEvaluator)
      ? 'committee'
      : 'evaluator';
  const next = nextAction(dossier.status, perspective);

  let nextCta: ReactNode = null;
  if (next.yourTurn) {
    if (perspective === 'researcher') {
      nextCta =
        missingDocTypes.length > 0 ? (
          <a href="#pieces" className="btn btn-primary">
            Ajouter les pièces ({missingDocTypes.length} manquante{missingDocTypes.length > 1 ? 's' : ''})
          </a>
        ) : (
          <a href="#soumission" className="btn btn-primary">
            Aller à la soumission
          </a>
        );
    } else if (perspective === 'evaluator' && dossier.status === 'IN_EVALUATION') {
      nextCta = (
        <Link to={`/certification/dossiers/${dossier.id}/evaluation`} className="btn btn-primary">
          Aller à l&apos;évaluation
        </Link>
      );
    } else if (perspective === 'evaluator') {
      nextCta = (
        <a href="#instruction" className="btn btn-primary">
          Aller à l&apos;instruction
        </a>
      );
    } else if (perspective === 'committee') {
      nextCta = (
        <Link to="/certification/decisions" className="btn btn-primary">
          Ouvrir les décisions
        </Link>
      );
    }
  }

  return (
    <div className="stack">
      <div className="page-header">
        <div>
          <Link to={backTo} className="back-link">
            <ArrowLeft size={14} />
            Retour à la liste
          </Link>
          <h1>{dossier.aiName}</h1>
          <p className="page-subtitle">
            {dossier.organization} · version {dossier.aiVersion} · {dossier.type === 'RECERTIFICATION' ? 'recertification' : 'première certification'}
          </p>
          <div style={{ display: 'flex', gap: '0.4rem', flexWrap: 'wrap', marginTop: '0.6rem' }}>
            <StatusBadge status={dossier.status} />
            <StatusBadge status={dossier.riskClass} />
            <span className="ref-tag" title="Identifiant du dossier">
              Réf. <code>{dossier.id.length > 14 ? `${dossier.id.slice(0, 8)}…` : dossier.id}</code>
            </span>
          </div>
        </div>

        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          {isEvaluator && (dossier.status === 'IN_EVALUATION' || dossier.status === 'EVALUATED') && (
            <Link to={`/certification/dossiers/${dossier.id}/evaluation`} className="btn btn-primary">
              Ouvrir l&apos;évaluation
            </Link>
          )}
          <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
            <RefreshCw size={15} />
            Actualiser
          </button>
        </div>
      </div>

      {actionError && <div className="error-banner" style={{ marginBottom: 0 }}>{actionError}</div>}
      {actionSuccess && <div className="success-banner" style={{ marginBottom: 0 }}>{actionSuccess}</div>}

      <section className="card stack" style={{ gap: '1.1rem' }}>
        <ProcessSteps status={dossier.status} />
        <NextStepPanel action={next}>{nextCta}</NextStepPanel>
      </section>

      {openComplement && (
        <div className="warning-banner" style={{ marginBottom: 0 }}>
          <div style={{ display: 'flex', alignItems: 'flex-start', gap: '0.6rem' }}>
            <AlertTriangle size={18} style={{ flexShrink: 0, marginTop: 2 }} />
            <div>
              <strong>Complément demandé (tour {openComplement.round})</strong> — échéance le{' '}
              <strong>{formatDateTime(openComplement.dueAt)}</strong>
              <p style={{ marginTop: '0.3rem' }}>{openComplement.message}</p>
            </div>
          </div>
        </div>
      )}

      {/* Snapshot metadata */}
      <section className="card">
        <h2 style={{ fontSize: '1.05rem', marginBottom: '0.75rem' }}>Fiche du dossier</h2>
        <div className="kv-list">
          <div>
            <div className="kv-label">Référence du dossier</div>
            <div className="kv-value">
              <code>{dossier.id}</code>
            </div>
          </div>
          <div>
            <div className="kv-label">Identifiant du système d&apos;IA</div>
            <div className="kv-value">
              <code>{dossier.aiId}</code>
            </div>
          </div>
          <div>
            <div className="kv-label">Ouvert le</div>
            <div className="kv-value">{formatDateTime(dossier.openedAt)}</div>
          </div>
          <div>
            <div className="kv-label">Soumis le</div>
            <div className="kv-value">{formatDateTime(dossier.submittedAt)}</div>
          </div>
          <div>
            <div className="kv-label">Clôturé le</div>
            <div className="kv-value">{formatDateTime(dossier.closedAt)}</div>
          </div>
          <div>
            <div className="kv-label">Secteur public</div>
            <div className="kv-value">{dossier.publicSector ? 'Oui' : 'Non'}</div>
          </div>
          <div>
            <div className="kv-label">Certification obligatoire</div>
            <div className="kv-value">{dossier.certificationRequired ? 'Oui' : 'Non'}</div>
          </div>
          <div>
            <div className="kv-label">Tours de complément</div>
            <div className="kv-value">{dossier.complementRound}</div>
          </div>
          {dossier.assignedEvaluatorUid && (
            <div>
              <div className="kv-label">Évaluateur assigné</div>
              <div className="kv-value">
                <code>{dossier.assignedEvaluatorUid}</code>
              </div>
            </div>
          )}
          {dossier.previousDossierId && (
            <div>
              <div className="kv-label">Dossier précédent</div>
              <div className="kv-value">
                <Link to={`/certification/dossiers/${dossier.previousDossierId}`}>
                  <code>{dossier.previousDossierId}</code>
                </Link>
              </div>
            </div>
          )}
        </div>
      </section>

      {/* Documents & Completeness */}
      <section className="card stack" id="pieces">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.5rem' }}>
          <div>
            <h2 style={{ fontSize: '1.05rem' }}>Pièces justificatives ({dossier.documents.length})</h2>
            <p className="page-subtitle">
              Pièces obligatoires avant soumission (classe de risque : {statusLabel(dossier.riskClass).replace('Risque ', '')}).
            </p>
          </div>
        </div>

        <div className="grid-3">
          {requiredDocTypes.map((type) => {
            const ok = presentDocTypes.has(type);
            return (
              <div
                key={type}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: '0.5rem',
                  padding: '0.6rem 0.8rem',
                  borderRadius: 'var(--radius-sm)',
                  border: '1px solid var(--border)',
                  background: ok ? 'var(--success-bg)' : 'var(--mint-soft)',
                  color: ok ? 'var(--success)' : 'var(--text)',
                  fontSize: '0.84rem',
                  fontWeight: 600,
                }}
              >
                {ok ? <CheckCircle2 size={16} /> : <CircleDashed size={16} />}
                <span>{DOC_TYPE_LABELS[type]}</span>
              </div>
            );
          })}
        </div>

        {canEditAsResearcher && (
          <form className="toolbar" style={{ marginBottom: 0 }} onSubmit={handleUpload}>
            <div className="field">
              <label htmlFor="doc-type-select">Type de pièce</label>
              <select
                id="doc-type-select"
                className="select-input"
                value={docType}
                onChange={(e) => setDocType(e.target.value as DocType)}
              >
                {Object.entries(DOC_TYPE_LABELS).map(([key, label]) => (
                  <option key={key} value={key}>
                    {label}
                  </option>
                ))}
              </select>
            </div>

            <div className="field" style={{ flex: '1 1 240px' }}>
              <label htmlFor="doc-file-input">Fichier (PDF, CSV, JSON, TXT, MD)</label>
              <input
                key={fileInputKey}
                id="doc-file-input"
                type="file"
                className="text-input"
                onChange={(e) => setSelectedFile(e.target.files?.[0] ?? null)}
              />
            </div>

            <button type="submit" className="btn btn-primary" disabled={uploading || !selectedFile}>
              <Upload size={15} />
              {uploading ? 'Téléversement...' : 'Ajouter la pièce'}
            </button>
          </form>
        )}

        {dossier.documents.length === 0 ? (
          <div className="empty-state">Aucune pièce téléversée pour le moment.</div>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Type</th>
                  <th>Fichier</th>
                  <th>Taille</th>
                  <th>SHA-256</th>
                  <th>Ajouté le</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {dossier.documents.map((doc) => {
                  const isBusy = busyDocId === doc.id;
                  return (
                    <tr key={doc.id}>
                      <td>
                        {DOC_TYPE_LABELS[doc.docType] ?? doc.docType}
                      </td>
                      <td>
                        <strong>{doc.fileName}</strong>
                        <div style={{ fontSize: '0.76rem', color: 'var(--text-muted)' }}>{doc.contentType}</div>
                      </td>
                      <td>{formatBytes(doc.sizeBytes)}</td>
                      <td>
                        <code title={doc.sha256}>{doc.sha256.slice(0, 12)}…</code>
                      </td>
                      <td>{formatDateTime(doc.uploadedAt)}</td>
                      <td>
                        <div style={{ display: 'flex', gap: '0.4rem' }}>
                          <button
                            type="button"
                            className="btn btn-sm"
                            disabled={isBusy}
                            onClick={() => void handleDownload(doc.id, doc.fileName)}
                          >
                            <Download size={14} />
                            Télécharger
                          </button>
                          {canEditAsResearcher && (
                            <button
                              type="button"
                              className="btn btn-sm btn-danger"
                              disabled={isBusy}
                              onClick={() => void handleDeleteDocument(doc.id, doc.fileName)}
                            >
                              <Trash2 size={14} />
                              Supprimer
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>

      {/* Researcher Workflow Actions & Option B Prediction Endpoint */}
      {isResearcher && (
        <div className="grid-2" id="soumission">
          <section className="card stack">
            <h2 style={{ fontSize: '1.05rem' }}>Soumission &amp; Retrait</h2>

            {isEditable ? (
              <>
                {missingDocTypes.length > 0 && (
                  <div className="info-banner" style={{ marginBottom: 0 }}>
                    Pièces manquantes avant soumission :{' '}
                    <strong>{missingDocTypes.map((t) => DOC_TYPE_LABELS[t]).join(', ')}</strong>.
                  </div>
                )}

                {dossier.status === 'COMPLEMENT_REQUESTED' && (
                  <div className="field">
                    <label htmlFor="complement-answer">Réponse au complément demandé (optionnelle)</label>
                    <textarea
                      id="complement-answer"
                      className="textarea-input"
                      placeholder="Précisez les éléments ou corrections apportés..."
                      value={complementAnswer}
                      onChange={(e) => setComplementAnswer(e.target.value)}
                    />
                  </div>
                )}

                <div style={{ display: 'flex', gap: '0.6rem', flexWrap: 'wrap' }}>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={submitting || missingDocTypes.length > 0}
                    onClick={() => void handleSubmitDossier()}
                  >
                    <Send size={15} />
                    {submitting
                      ? 'Soumission...'
                      : dossier.status === 'COMPLEMENT_REQUESTED'
                        ? 'Renvoyer le dossier complété'
                        : 'Soumettre le dossier'}
                  </button>
                </div>
              </>
            ) : (
              <p className="page-subtitle">
                Le dossier est à l&apos;étape « {statusLabel(dossier.status)} » : il n&apos;est plus modifiable.
              </p>
            )}

            {isWithdrawable && (
              <div style={{ borderTop: '1px solid var(--border)', paddingTop: '0.85rem' }}>
                {!confirmWithdraw ? (
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    onClick={() => setConfirmWithdraw(true)}
                  >
                    <XCircle size={14} />
                    Retirer ce dossier
                  </button>
                ) : (
                  <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                    <span style={{ fontSize: '0.84rem', color: 'var(--danger)', fontWeight: 600 }}>
                      Confirmer le retrait définitif ?
                    </span>
                    <button
                      type="button"
                      className="btn btn-danger btn-sm"
                      disabled={withdrawing}
                      onClick={() => void handleWithdrawDossier()}
                    >
                      {withdrawing ? 'Retrait...' : 'Oui, retirer'}
                    </button>
                    <button
                      type="button"
                      className="btn btn-sm"
                      disabled={withdrawing}
                      onClick={() => setConfirmWithdraw(false)}
                    >
                      Annuler
                    </button>
                  </div>
                )}
              </div>
            )}
          </section>

          <section className="card stack">
            <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
              <Globe size={18} color="var(--teal)" />
              <h2 style={{ fontSize: '1.05rem' }}>Évaluation automatique (facultatif)</h2>
            </div>
            <p className="page-subtitle">
              Indiquez l&apos;adresse de prédiction de votre modèle : l&apos;agence pourra alors le tester automatiquement sur un jeu de données scellé, sans que vous y ayez accès.
            </p>

            {dossier.predictionEndpointUrl && (
              <div style={{ fontSize: '0.84rem' }}>
                Endpoint actuel : <code>{dossier.predictionEndpointUrl}</code>
              </div>
            )}

            {!isTerminal ? (
              <form className="stack" style={{ gap: '0.75rem' }} onSubmit={handleSaveEndpoint}>
                <div className="field">
                  <label htmlFor="endpoint-url">URL de prédiction</label>
                  <input
                    id="endpoint-url"
                    type="url"
                    className="text-input"
                    placeholder="https://modele.exemple.ma/predict"
                    value={endpointUrl}
                    onChange={(e) => setEndpointUrl(e.target.value)}
                    required
                  />
                </div>
                <div className="field">
                  <label htmlFor="endpoint-apikey">Clé API (optionnelle, jamais réaffichée)</label>
                  <input
                    id="endpoint-apikey"
                    type="password"
                    className="text-input"
                    placeholder="Laisser vide si aucune ou inchangée"
                    value={endpointApiKey}
                    onChange={(e) => setEndpointApiKey(e.target.value)}
                  />
                </div>
                <div>
                  <button
                    type="submit"
                    className="btn btn-primary"
                    disabled={savingEndpoint || !endpointUrl.trim()}
                  >
                    {savingEndpoint ? 'Enregistrement...' : "Enregistrer l'endpoint"}
                  </button>
                </div>
              </form>
            ) : (
              <p className="page-subtitle">Dossier clôturé : modification de l&apos;endpoint impossible.</p>
            )}
          </section>
        </div>
      )}

      {/* Evaluator Review Actions (Phase 3) */}
      {isEvaluator && (
        <section className="card stack" id="instruction">
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <ClipboardCheck size={18} color="var(--teal)" />
            <h2 style={{ fontSize: '1.05rem' }}>Instruction du dossier</h2>
          </div>

          {dossier.status === 'SUBMITTED' && (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.75rem' }}>
              <p className="page-subtitle" style={{ marginTop: 0 }}>
                La prise en charge vérifie que le système d&apos;IA est toujours enregistré dans le registre AI-GRC.
              </p>
              <button
                type="button"
                className="btn btn-primary"
                disabled={claiming}
                onClick={() => void handleClaimDossier()}
              >
                <ShieldCheck size={15} />
                {claiming ? 'Prise en charge...' : 'Prendre en charge'}
              </button>
            </div>
          )}

          {dossier.status === 'UNDER_REVIEW' && (
            <div className="grid-2">
              <form className="stack" style={{ gap: '0.75rem' }} onSubmit={handleRequestComplement}>
                <h3 style={{ fontSize: '0.95rem' }}>Demander un complément</h3>
                <div className="field">
                  <label htmlFor="evaluator-complement-msg">Message au chercheur</label>
                  <textarea
                    id="evaluator-complement-msg"
                    className="textarea-input"
                    placeholder="Précisez les pièces manquantes ou corrections requises..."
                    value={complementMessage}
                    onChange={(e) => setComplementMessage(e.target.value)}
                    required
                  />
                </div>
                <div>
                  <button
                    type="submit"
                    className="btn"
                    disabled={requestingComplement || !complementMessage.trim()}
                  >
                    <MessageSquarePlus size={15} />
                    {requestingComplement ? 'Envoi...' : 'Demander un complément'}
                  </button>
                </div>
              </form>

              <div className="stack" style={{ justifyContent: 'space-between' }}>
                <div>
                  <h3 style={{ fontSize: '0.95rem', marginBottom: '0.35rem' }}>Validation de recevabilité</h3>
                  <p className="page-subtitle" style={{ marginTop: 0 }}>
                    Si toutes les pièces sont conformes, acceptez le dossier pour lancer l&apos;évaluation sur un jeu
                    de test scellé.
                  </p>
                </div>
                <div>
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={accepting}
                    onClick={() => void handleAcceptForEvaluation()}
                  >
                    <CheckCircle2 size={15} />
                    {accepting ? 'Validation...' : 'Accepter pour évaluation'}
                  </button>
                </div>
              </div>
            </div>
          )}

          {(dossier.status === 'IN_EVALUATION' || dossier.status === 'EVALUATED') && (
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '0.75rem' }}>
              <p className="page-subtitle" style={{ marginTop: 0 }}>
                {dossier.status === 'IN_EVALUATION'
                  ? "Le dossier est prêt : saisissez les résultats fournis ou lancez un test automatique sur jeu scellé."
                  : "L'évaluation est finalisée. Consultez les résultats et le rapport figé."}
              </p>
              <Link to={`/certification/dossiers/${dossier.id}/evaluation`} className="btn btn-primary">
                Accéder à l&apos;évaluation
              </Link>
            </div>
          )}

          {dossier.status !== 'SUBMITTED' &&
            dossier.status !== 'UNDER_REVIEW' &&
            dossier.status !== 'IN_EVALUATION' &&
            dossier.status !== 'EVALUATED' && (
              <p className="page-subtitle" style={{ marginTop: 0 }}>
                Aucune action d&apos;instruction à l&apos;étape « {statusLabel(dossier.status)} ».
              </p>
            )}
        </section>
      )}

      {/* Complement Request History */}
      {dossier.complementRequests.length > 0 && (
        <section className="card stack">
          <h2 style={{ fontSize: '1.05rem' }}>Demandes de compléments</h2>
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Tour</th>
                  <th>Message de l&apos;évaluateur</th>
                  <th>Demandé le</th>
                  <th>Échéance</th>
                  <th>Répondu le</th>
                </tr>
              </thead>
              <tbody>
                {dossier.complementRequests.map((req) => (
                  <tr key={req.id}>
                    <td>#{req.round}</td>
                    <td>{req.message}</td>
                    <td>{formatDateTime(req.requestedAt)}</td>
                    <td>{formatDateTime(req.dueAt)}</td>
                    <td>{req.answeredAt ? formatDateTime(req.answeredAt) : <StatusBadge status="EN_ATTENTE" />}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {/* Committee Decisions */}
      {dossier.decisions.length > 0 && (
        <section className="card stack">
          <h2 style={{ fontSize: '1.05rem' }}>Décisions du comité</h2>
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Version</th>
                  <th>Nature</th>
                  <th>Issue</th>
                  <th>Justification</th>
                  <th>Date</th>
                  <th>Certificat</th>
                </tr>
              </thead>
              <tbody>
                {dossier.decisions.map((dec) => (
                  <tr key={dec.id}>
                    <td>v{dec.versionNo}</td>
                    <td>{dec.kind}</td>
                    <td>
                      <StatusBadge status={dec.outcome} />
                    </td>
                    <td>{dec.justification}</td>
                    <td>{formatDateTime(dec.decidedAt)}</td>
                    <td>
                      {dec.certificateNumber ? (
                        <div>
                          <code>{dec.certificateNumber}</code>
                          {dec.nextRecertificationAt && (
                            <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                              Recertif. {formatDate(dec.nextRecertificationAt)}
                            </div>
                          )}
                        </div>
                      ) : (
                        '—'
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {/* Audit Timeline */}
      <section className="card stack">
        <h2 style={{ fontSize: '1.05rem' }}>Journal des transitions ({dossier.history.length})</h2>
        {dossier.history.length === 0 ? (
          <div className="empty-state">Aucun événement enregistré.</div>
        ) : (
          <ul className="timeline-list">
            {dossier.history.map((entry, idx) => (
              <li key={`${entry.at}-${entry.action}-${idx}`} className="timeline-item">
                <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
                  <strong>{humanizeAction(entry.action)}</strong>
                  {entry.from && entry.to && (
                    <span style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                      {statusLabel(entry.from)} → {statusLabel(entry.to)}
                    </span>
                  )}
                </div>
                <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>{formatDateTime(entry.at)}</div>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
