import { useCallback, useEffect, useState } from 'react';
import { ArrowRight, FolderPlus, RefreshCw } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../../../shared/auth/AuthContext';
import { ROLES } from '../../../shared/auth/jwt';
import { StatusBadge } from '../../../shared/layout/StatusBadge';
import { s2Api } from '../api/s2Api';
import type { DossierStatus, DossierSummary } from '../types';
import { describeApiError, formatDateTime } from '../utils/formatters';
import { WORKFLOW_STEPS, nextAction, type Perspective } from '../utils/workflow';

interface Task {
  key: string;
  count: number | null;
  label: string;
  hint: string;
  to: string;
  cta: string;
  urgent?: boolean;
}

interface RecentList {
  title: string;
  empty: string;
  items: DossierSummary[];
  perspective: Perspective;
  moreTo: string;
}

const RESEARCHER_ACTIVE: DossierStatus[] = ['SUBMITTED', 'UNDER_REVIEW', 'IN_EVALUATION', 'EVALUATED'];

export function HomePage() {
  const { token, user, hasRole } = useAuth();
  const navigate = useNavigate();
  const isResearcher = hasRole(ROLES.CHERCHEUR);
  const isEvaluator = hasRole(ROLES.AGENT_AGENCE);
  const isCommittee = hasRole(ROLES.MEMBRE_COMITE_CERT);

  const [tasks, setTasks] = useState<Task[]>([]);
  const [lists, setLists] = useState<RecentList[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!token || !user) return;
    setLoading(true);
    setError(null);
    const nextTasks: Task[] = [];
    const nextLists: RecentList[] = [];
    try {
      if (isResearcher) {
        const mine = await s2Api.listMyDossiers(token, 0, 100);
        const by = (statuses: DossierStatus[]) => mine.content.filter((d) => statuses.includes(d.status)).length;
        nextTasks.push(
          {
            key: 'complement',
            count: by(['COMPLEMENT_REQUESTED']),
            label: 'Compléments à fournir',
            hint: 'L’agence attend une réponse de votre part.',
            to: '/certification/dossiers/mine',
            cta: 'Répondre',
            urgent: true,
          },
          {
            key: 'draft',
            count: by(['DRAFT']),
            label: 'Dossiers à soumettre',
            hint: 'Brouillons à compléter avant envoi.',
            to: '/certification/dossiers/mine',
            cta: 'Compléter',
          },
          {
            key: 'active',
            count: by(RESEARCHER_ACTIVE),
            label: 'Dossiers en cours',
            hint: 'Instruction, évaluation ou décision en cours.',
            to: '/certification/dossiers/mine',
            cta: 'Suivre',
          },
          {
            key: 'certified',
            count: by(['CERTIFIED']),
            label: 'IA certifiées',
            hint: 'Publiées au registre public.',
            to: '/certification/registry',
            cta: 'Voir le registre',
          },
        );
        nextLists.push({
          title: 'Mes derniers dossiers',
          empty: 'Vous n’avez pas encore de dossier. Commencez par en ouvrir un.',
          items: [...mine.content].sort((a, b) => b.updatedAt.localeCompare(a.updatedAt)).slice(0, 5),
          perspective: 'researcher',
          moreTo: '/certification/dossiers/mine',
        });
      }

      if (isEvaluator) {
        const [submitted, review, evaluation] = await Promise.all([
          s2Api.listStaffDossiers({ status: 'SUBMITTED', size: 5 }, token),
          s2Api.listStaffDossiers({ status: 'UNDER_REVIEW', assignedTo: user.uid, size: 1 }, token),
          s2Api.listStaffDossiers({ status: 'IN_EVALUATION', assignedTo: user.uid, size: 1 }, token),
        ]);
        nextTasks.push(
          {
            key: 'submitted',
            count: submitted.totalElements,
            label: 'Nouveaux dossiers',
            hint: 'Soumis et en attente de prise en charge.',
            to: '/certification/review',
            cta: 'Prendre en charge',
            urgent: true,
          },
          {
            key: 'review',
            count: review.totalElements,
            label: 'Recevabilité à vérifier',
            hint: 'Dossiers qui vous sont attribués.',
            to: '/certification/review',
            cta: 'Vérifier',
          },
          {
            key: 'evaluation',
            count: evaluation.totalElements,
            label: 'Évaluations à mener',
            hint: 'Dossiers acceptés, prêts à être testés.',
            to: '/certification/review',
            cta: 'Évaluer',
          },
        );
        nextLists.push({
          title: 'Dossiers en attente de prise en charge',
          empty: 'Aucun nouveau dossier pour le moment.',
          items: submitted.content,
          perspective: 'evaluator',
          moreTo: '/certification/review',
        });
      }

      if (isCommittee) {
        const [evaluated, incidents] = await Promise.all([
          s2Api.listStaffDossiers({ status: 'EVALUATED', size: 5 }, token),
          s2Api.listSuspensionCases({ status: 'OPEN', size: 1 }, token),
        ]);
        nextTasks.push(
          {
            key: 'decide',
            count: evaluated.totalElements,
            label: 'Décisions à rendre',
            hint: 'Rapports d’évaluation finalisés.',
            to: '/certification/decisions',
            cta: 'Décider',
            urgent: true,
          },
          {
            key: 'incidents',
            count: incidents.totalElements,
            label: 'Incidents à examiner',
            hint: 'Signalés par le MACERT sur des IA certifiées.',
            to: '/certification/suspensions',
            cta: 'Examiner',
            urgent: true,
          },
        );
        nextLists.push({
          title: 'Dossiers en attente de décision',
          empty: 'Aucun dossier n’attend de décision.',
          items: evaluated.content,
          perspective: 'committee',
          moreTo: '/certification/decisions',
        });
      }
    } catch (err) {
      setError(describeApiError(err, 'Impossible de charger votre tableau de bord.'));
    } finally {
      setTasks(nextTasks);
      setLists(nextLists);
      setLoading(false);
    }
  }, [token, user, isResearcher, isEvaluator, isCommittee]);

  useEffect(() => {
    void load();
  }, [load]);

  if (!user) return null;

  return (
    <div className="stack" style={{ gap: '1.25rem' }}>
      <div className="page-header">
        <div>
          <h1>Bonjour {user.uid}</h1>
          <p className="page-subtitle">Voici ce qui vous attend aujourd’hui.</p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
          {isResearcher && (
            <Link to="/certification/dossiers/mine#nouveau" className="btn btn-primary">
              <FolderPlus size={15} />
              Nouveau dossier
            </Link>
          )}
          <button type="button" className="btn" onClick={() => void load()} disabled={loading}>
            <RefreshCw size={15} />
            Actualiser
          </button>
        </div>
      </div>

      {error && <div className="error-banner" style={{ marginBottom: 0 }}>{error}</div>}

      <section>
        <h2 className="section-title">À faire</h2>
        <div className="task-grid">
          {tasks.map((task) => {
            const highlight = task.urgent && (task.count ?? 0) > 0;
            return (
              <Link key={task.key} to={task.to} className={`task-tile${highlight ? ' task-tile-urgent' : ''}`}>
                <span className="task-count">{loading ? '…' : task.count ?? '—'}</span>
                <span className="task-label">{task.label}</span>
                <span className="task-hint">{task.hint}</span>
                <span className="task-cta">
                  {task.cta} <ArrowRight size={14} />
                </span>
              </Link>
            );
          })}
        </div>
      </section>

      {lists.map((list) => (
        <section className="card stack" key={list.title}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', gap: '0.5rem', flexWrap: 'wrap' }}>
            <h2>{list.title}</h2>
            <Link to={list.moreTo} style={{ fontSize: '0.82rem' }}>
              Tout voir
            </Link>
          </div>
          {list.items.length === 0 ? (
            <div className="empty-state">{loading ? 'Chargement…' : list.empty}</div>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Système d’IA</th>
                    <th>Statut</th>
                    <th>Prochaine étape</th>
                    <th>Mis à jour</th>
                  </tr>
                </thead>
                <tbody>
                  {list.items.map((d) => {
                    const next = nextAction(d.status, list.perspective);
                    return (
                      <tr key={d.id} className="clickable-row" onClick={() => navigate(`/certification/dossiers/${d.id}`)}>
                        <td>
                          <strong>{d.aiName}</strong>
                          <div className="cell-sub">{d.organization}</div>
                        </td>
                        <td>
                          <StatusBadge status={d.status} />
                        </td>
                        <td>
                          <span className={next.yourTurn ? 'next-inline next-inline-you' : 'next-inline'}>{next.short}</span>
                        </td>
                        <td>{formatDateTime(d.updatedAt)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>
      ))}

      <section className="card">
        <h2 style={{ marginBottom: '0.9rem' }}>Le parcours de certification</h2>
        <ol className="journey">
          {WORKFLOW_STEPS.map((step, i) => (
            <li key={step.key}>
              <span className="journey-num">{i + 1}</span>
              <strong>{step.label}</strong>
              <span>{step.hint}</span>
            </li>
          ))}
        </ol>
      </section>
    </div>
  );
}
