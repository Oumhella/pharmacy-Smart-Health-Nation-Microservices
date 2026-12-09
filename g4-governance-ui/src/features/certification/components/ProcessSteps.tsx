import type { ReactNode } from 'react';
import { Check } from 'lucide-react';
import type { DossierStatus } from '../types';
import { WORKFLOW_STEPS, stepIndexOf } from '../utils/workflow';
import type { NextAction } from '../utils/workflow';

/** Horizontal progress bar of the five certification stages. */
export function ProcessSteps({ status }: { status: DossierStatus }) {
  const current = stepIndexOf(status);
  const stopped = current < 0;
  const finished = status === 'CERTIFIED' || status === 'REJECTED';

  return (
    <ol className={`steps${stopped ? ' steps-stopped' : ''}`} aria-label="Avancement du dossier">
      {WORKFLOW_STEPS.map((step, i) => {
        const done = !stopped && (i < current || (finished && i === current));
        const active = !stopped && !finished && i === current;
        const state = done ? 'done' : active ? 'active' : 'todo';
        const label = i === 4 && status === 'REJECTED' ? 'Refus' : i === 4 && status === 'CERTIFIED' ? 'Certifié' : step.label;
        return (
          <li key={step.key} className={`step step-${state}`} aria-current={active ? 'step' : undefined}>
            <span className="step-dot">{done ? <Check size={13} strokeWidth={3} /> : i + 1}</span>
            <span className="step-text">
              <span className="step-label">{label}</span>
              <span className="step-hint">{step.hint}</span>
            </span>
          </li>
        );
      })}
    </ol>
  );
}

/** "What to do now" panel shown under the progress bar. */
export function NextStepPanel({ action, children }: { action: NextAction; children?: ReactNode }) {
  return (
    <div className={`next-step next-step-${action.tone}`}>
      <div className="next-step-body">
        <span className="next-step-eyebrow">{action.yourTurn ? 'À vous d’agir' : 'Étape suivante'}</span>
        <strong className="next-step-title">{action.title}</strong>
        <p className="next-step-detail">{action.detail}</p>
      </div>
      {children && <div className="next-step-cta">{children}</div>}
    </div>
  );
}
