import type { DossierStatus } from '../types';

/** The five stages a certification dossier goes through, in order. */
export const WORKFLOW_STEPS = [
  { key: 'deposit', label: 'Dépôt', hint: 'Le chercheur prépare le dossier' },
  { key: 'review', label: 'Recevabilité', hint: 'L’agence vérifie les pièces' },
  { key: 'evaluation', label: 'Évaluation', hint: 'Tests sur jeu scellé' },
  { key: 'decision', label: 'Décision', hint: 'Le comité statue' },
  { key: 'result', label: 'Résultat', hint: 'Certificat ou refus' },
] as const;

const STEP_OF_STATUS: Record<DossierStatus, number> = {
  DRAFT: 0,
  SUBMITTED: 1,
  UNDER_REVIEW: 1,
  COMPLEMENT_REQUESTED: 1,
  IN_EVALUATION: 2,
  EVALUATED: 3,
  CERTIFIED: 4,
  REJECTED: 4,
  WITHDRAWN: -1,
  EXPIRED: -1,
};

export function stepIndexOf(status: DossierStatus): number {
  return STEP_OF_STATUS[status] ?? 0;
}

export function isClosed(status: DossierStatus): boolean {
  return status === 'CERTIFIED' || status === 'REJECTED' || status === 'WITHDRAWN' || status === 'EXPIRED';
}

export type Perspective = 'researcher' | 'evaluator' | 'committee';

export interface NextAction {
  /** Short text for tables. */
  short: string;
  /** Sentence for the "next step" panel. */
  title: string;
  detail: string;
  /** True when the current user is the one expected to act. */
  yourTurn: boolean;
  tone: 'action' | 'waiting' | 'done' | 'closed';
}

const wait = (short: string, title: string, detail: string): NextAction => ({
  short,
  title,
  detail,
  yourTurn: false,
  tone: 'waiting',
});

const act = (short: string, title: string, detail: string): NextAction => ({
  short,
  title,
  detail,
  yourTurn: true,
  tone: 'action',
});

function closedAction(status: DossierStatus): NextAction | null {
  switch (status) {
    case 'CERTIFIED':
      return {
        short: 'Certifié',
        title: 'Le système d’IA est certifié',
        detail: 'Le certificat est publié au registre public. Une recertification sera demandée à l’échéance.',
        yourTurn: false,
        tone: 'done',
      };
    case 'REJECTED':
      return {
        short: 'Refusé',
        title: 'La certification a été refusée',
        detail: 'La justification du comité figure dans la section « Décisions du comité ». Un nouveau dossier peut être ouvert.',
        yourTurn: false,
        tone: 'closed',
      };
    case 'WITHDRAWN':
      return {
        short: 'Retiré',
        title: 'Le dossier a été retiré',
        detail: 'Aucune action n’est plus possible sur ce dossier.',
        yourTurn: false,
        tone: 'closed',
      };
    case 'EXPIRED':
      return {
        short: 'Expiré',
        title: 'Le dossier a expiré',
        detail: 'Le délai de réponse au complément est dépassé. Un nouveau dossier peut être ouvert.',
        yourTurn: false,
        tone: 'closed',
      };
    default:
      return null;
  }
}

/** What happens next for a dossier, seen by the given kind of user. */
export function nextAction(status: DossierStatus, who: Perspective): NextAction {
  const closed = closedAction(status);
  if (closed) return closed;

  if (who === 'researcher') {
    switch (status) {
      case 'DRAFT':
        return act(
          'Compléter et soumettre',
          'Complétez votre dossier puis soumettez-le',
          'Ajoutez les pièces obligatoires listées ci-dessous, puis cliquez sur « Soumettre le dossier ».',
        );
      case 'COMPLEMENT_REQUESTED':
        return act(
          'Répondre au complément',
          'L’agence vous demande un complément',
          'Lisez la demande, ajoutez ou remplacez les pièces concernées, puis renvoyez le dossier avant l’échéance.',
        );
      case 'SUBMITTED':
        return wait('Attente de l’agence', 'Dossier transmis à l’agence', 'Un évaluateur va prendre votre dossier en charge. Aucune action de votre part.');
      case 'UNDER_REVIEW':
        return wait('Vérification en cours', 'L’agence vérifie votre dossier', 'Vous serez sollicité si une pièce manque ou doit être corrigée.');
      case 'IN_EVALUATION':
        return wait(
          'Évaluation en cours',
          'Votre IA est en cours d’évaluation',
          'Pour une évaluation automatique, vérifiez que l’URL de prédiction de votre modèle est bien renseignée.',
        );
      case 'EVALUATED':
        return wait('Attente du comité', 'Évaluation terminée', 'Le rapport est figé et transmis au comité de certification pour décision.');
    }
  }

  if (who === 'evaluator') {
    switch (status) {
      case 'DRAFT':
        return wait('En préparation', 'Dossier en préparation', 'Le chercheur n’a pas encore soumis ce dossier.');
      case 'SUBMITTED':
        return act('Prendre en charge', 'Prenez ce dossier en charge', 'La prise en charge vous attribue le dossier et vérifie le système d’IA dans le registre AI-GRC.');
      case 'UNDER_REVIEW':
        return act(
          'Vérifier les pièces',
          'Vérifiez la recevabilité du dossier',
          'Si toutes les pièces sont conformes, acceptez-le pour évaluation. Sinon, demandez un complément au chercheur.',
        );
      case 'COMPLEMENT_REQUESTED':
        return wait('Attente du chercheur', 'Complément demandé au chercheur', 'Le dossier reviendra dans votre file dès qu’il sera renvoyé.');
      case 'IN_EVALUATION':
        return act('Évaluer', 'Lancez l’évaluation', 'Choisissez un jeu de test scellé, saisissez ou calculez les résultats, puis finalisez le rapport.');
      case 'EVALUATED':
        return wait('Attente du comité', 'Rapport transmis au comité', 'Le comité de certification doit maintenant rendre sa décision.');
    }
  }

  // committee
  if (status === 'EVALUATED') {
    return act('Décider', 'Rendez la décision du comité', 'Examinez le rapport d’évaluation figé, puis certifiez ou refusez avec une justification.');
  }
  return wait('Instruction en cours', 'Dossier en cours d’instruction', 'Le dossier sera soumis au comité une fois l’évaluation finalisée.');
}
