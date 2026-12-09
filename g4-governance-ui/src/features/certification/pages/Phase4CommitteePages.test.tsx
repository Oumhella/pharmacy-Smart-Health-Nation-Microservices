import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../../../shared/auth/AuthContext';
import { s2Api } from '../api/s2Api';
import type { DossierDetail, EvaluationItem, EvaluationReport, SuspensionCaseItem } from '../types';
import { CommitteeQueuePage } from './CommitteeQueuePage';
import { IndicatorsPage } from './IndicatorsPage';
import { SuspensionCasesPage } from './SuspensionCasesPage';

function fakeJwt(payload: Record<string, unknown>): string {
  const encode = (obj: Record<string, unknown>) =>
    btoa(JSON.stringify(obj)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode(payload)}.sig`;
}

function setCommitteeToken() {
  window.sessionStorage.setItem(
    'token',
    fakeJwt({
      uid: 'u-committee-01',
      roles: ['MEMBRE_COMITE_CERT'],
      exp: Math.floor(Date.now() / 1000) + 3600,
    }),
  );
}

describe('Phase 4 Committee & Indicators Pages', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    window.localStorage.clear();
    setCommitteeToken();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('CommitteeQueuePage inspects frozen report and submits CERTIFIED decision', async () => {
    vi.spyOn(s2Api, 'listStaffDossiers').mockResolvedValue({
      content: [
        {
          id: 'dos-eval-1',
          type: 'INITIAL',
          status: 'EVALUATED',
          aiId: 'ai-7f3a21',
          aiName: 'RetinaScan DX',
          organization: 'CHU Ibn Sina',
          riskClass: 'HIGH',
          openedAt: '2026-12-01T09:00:00Z',
          submittedAt: '2026-12-01T10:00:00Z',
          updatedAt: '2026-12-06T10:00:00Z',
          assignedEvaluatorUid: 'u-eval-01',
        },
      ],
      page: 0,
      size: 10,
      totalElements: 1,
    });

    const detail: DossierDetail = {
      id: 'dos-eval-1',
      type: 'INITIAL',
      status: 'EVALUATED',
      aiId: 'ai-7f3a21',
      aiVersion: '2.1.0',
      riskClass: 'HIGH',
      aiName: 'RetinaScan DX',
      organization: 'CHU Ibn Sina',
      publicSector: true,
      certificationRequired: true,
      openedAt: '2026-12-01T09:00:00Z',
      submittedAt: '2026-12-01T10:00:00Z',
      closedAt: null,
      updatedAt: '2026-12-06T10:00:00Z',
      assignedEvaluatorUid: 'u-eval-01',
      complementRound: 0,
      version: 4,
      previousDossierId: null,
      predictionEndpointUrl: null,
      documents: [],
      complementRequests: [],
      history: [],
      decisions: [],
    };
    vi.spyOn(s2Api, 'getDossierDetail').mockResolvedValue(detail);

    const finalizedEval: EvaluationItem = {
      id: 'eval-99',
      dossierId: 'dos-eval-1',
      testSetId: 'ts-1',
      mode: 'MANUAL',
      status: 'FINALIZED',
      riskClass: 'HIGH',
      startedAt: '2026-12-05T10:00:00Z',
      completedAt: '2026-12-05T10:15:00Z',
      finalizedAt: '2026-12-05T10:30:00Z',
      metrics: { sensitivity: 0.93, specificity: 0.91 },
      bias: { attribute: 'sex', maxGap: 0.02 },
      robustness: { perturbation: 'noise', drop: 0.01 },
      notes: 'Conforme',
      errorMessage: null,
      thresholdChecks: [{ criterion: 'minSensitivity', threshold: 0.9, value: 0.93, passed: true }],
      allThresholdsMet: true,
    };
    vi.spyOn(s2Api, 'listDossierEvaluations').mockResolvedValue([finalizedEval]);

    const frozenReport: EvaluationReport = {
      evaluationId: 'eval-99',
      dossierId: 'dos-eval-1',
      dossierType: 'INITIAL',
      aiId: 'ai-7f3a21',
      aiName: 'RetinaScan DX',
      aiVersion: '2.1.0',
      organization: 'CHU Ibn Sina',
      riskClass: 'HIGH',
      mode: 'MANUAL',
      testSet: {
        id: 'ts-1',
        name: 'Jeu scellé rétino T4',
        taskType: 'binary-classification',
        recordCount: 250,
        sha256: 'abc123',
      },
      metrics: { sensitivity: 0.93, specificity: 0.91 },
      bias: { attribute: 'sex', maxGap: 0.02 },
      robustness: { perturbation: 'noise', drop: 0.01 },
      notes: 'Conforme',
      thresholdChecks: [{ criterion: 'minSensitivity', threshold: 0.9, value: 0.93, passed: true }],
      allThresholdsMet: true,
      startedAt: '2026-12-05T10:00:00Z',
      completedAt: '2026-12-05T10:15:00Z',
      finalizedBy: 'u-eval-01',
      finalizedAt: '2026-12-05T10:30:00Z',
      note: 'Indicators are advisory: the decision belongs to the certification committee.',
    };
    vi.spyOn(s2Api, 'getEvaluationReport').mockResolvedValue(frozenReport);

    const decideSpy = vi.spyOn(s2Api, 'submitCommitteeDecision').mockResolvedValue({
      id: 'dec-1',
      kind: 'CERTIFICATION',
      outcome: 'CERTIFIED',
      versionNo: 1,
      justification: 'Tous les seuils HIGH sont satisfaits.',
      decidedAt: '2026-12-06T12:00:00Z',
      decidedBy: 'u-committee-01',
      registryEntryId: 'reg-1',
      certificateNumber: 'CERT-MA-2026-0001',
      registryStatus: 'CERTIFIED',
      nextRecertificationAt: '2027-12-06',
    });

    render(
      <AuthProvider>
        <MemoryRouter>
          <CommitteeQueuePage />
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText('RetinaScan DX')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Examiner' }));

    await waitFor(() => {
      expect(screen.getByText(/Rapport d'évaluation figé/i)).toBeInTheDocument();
      expect(screen.getByText(/Jeu scellé rétino T4/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/Justification obligatoire/i), {
      target: { value: 'Tous les seuils HIGH sont satisfaits.' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Enregistrer la décision/i }));

    await waitFor(() => {
      expect(decideSpy).toHaveBeenCalledWith(
        'dos-eval-1',
        { outcome: 'CERTIFIED', justification: 'Tous les seuils HIGH sont satisfaits.' },
        expect.any(String),
      );
      expect(screen.getByText(/Certificat CERT-MA-2026-0001 publié au registre/i)).toBeInTheDocument();
    });
  });

  it('SuspensionCasesPage resolves case, retries S3 outbox, and starts recertification', async () => {
    const openCase: SuspensionCaseItem = {
      id: 'case-1',
      referenceS2: 'SUSP-2026-0001',
      status: 'OPEN',
      incidentId: 'INC-9001',
      aiId: 'ai-7f3a21',
      certificateNumber: 'CERT-MA-2026-0001',
      severity: 'GRAVE',
      summary: 'Faux négatifs critiques signalés en clinique.',
      establishmentId: 'chu-rabat',
      riskClassFromS3: 'HIGH',
      qualifiedAt: '2026-12-06T09:00:00Z',
      receivedAt: '2026-12-06T09:05:00Z',
      receivedFrom: 'ms-macert-soc',
      alreadySuspended: false,
      resolvedAt: null,
      resolvedBy: null,
      decisionId: null,
      registryStatus: 'SUSPENDED',
      s3Deliveries: [
        {
          decision: 'SUSPENSION_IMMEDIATE',
          status: 'ECHEC',
          attempts: 3,
          nextAttemptAt: null,
          lastError: 'S3 timeout',
          acknowledgedAt: null,
        },
      ],
    };

    vi.spyOn(s2Api, 'listSuspensionCases').mockResolvedValue({
      content: [openCase],
      page: 0,
      size: 10,
      totalElements: 1,
    });
    vi.spyOn(s2Api, 'getSuspensionCase').mockResolvedValue(openCase);

    const resolveSpy = vi.spyOn(s2Api, 'resolveSuspensionCase').mockResolvedValue({
      ...openCase,
      status: 'CONFIRMED',
      resolvedAt: '2026-12-06T12:15:00Z',
      resolvedBy: 'u-committee-01',
    });
    const retrySpy = vi.spyOn(s2Api, 'retrySuspensionS3Deliveries').mockResolvedValue({ requeued: 1 });
    const recertSpy = vi.spyOn(s2Api, 'startRecertification').mockResolvedValue({
      id: 'dos-recert-1',
      type: 'RECERTIFICATION',
      status: 'DRAFT',
      aiId: 'ai-7f3a21',
      aiVersion: '2.1.0',
      riskClass: 'HIGH',
      aiName: 'RetinaScan DX',
      organization: 'CHU Ibn Sina',
      publicSector: true,
      certificationRequired: true,
      openedAt: '2026-12-06T12:20:00Z',
      version: 0,
    });

    render(
      <AuthProvider>
        <MemoryRouter>
          <SuspensionCasesPage />
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText('SUSP-2026-0001')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Inspecter' }));

    await waitFor(() => {
      expect(screen.getByText(/Faux négatifs critiques signalés en clinique/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/Justification obligatoire/i), {
      target: { value: 'Suspension confirmée en attente de correctif.' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Enregistrer la résolution/i }));

    await waitFor(() => {
      expect(resolveSpy).toHaveBeenCalledWith(
        'case-1',
        { outcome: 'CONFIRMED', justification: 'Suspension confirmée en attente de correctif.' },
        expect.any(String),
      );
    });

    fireEvent.click(screen.getByRole('button', { name: /Relancer les envois en échec/i }));
    await waitFor(() => {
      expect(retrySpy).toHaveBeenCalledWith('case-1', expect.any(String));
    });

    fireEvent.click(screen.getByRole('button', { name: /Démarrer une recertification/i }));
    await waitFor(() => {
      expect(recertSpy).toHaveBeenCalledWith('ai-7f3a21', expect.any(String));
    });
  });

  it('IndicatorsPage displays KPIs, status distribution, M2 and S3 outbox health', async () => {
    vi.spyOn(s2Api, 'getIndicators').mockResolvedValue({
      averageProcessingDays: 4.5,
      averageProcessingDaysExcludingComplements: 3.0,
      decidedDossiers: 6,
      dossiersByStatus: {
        DRAFT: 1,
        SUBMITTED: 2,
        CERTIFIED: 5,
      },
      certifiedCount: 5,
      suspendedCount: 1,
      publicSectorCertifiedCount: 3,
      suspensionCases: {
        open: 1,
        resolved: 2,
        resolvedWithin30Days: 2,
        averageReviewDays: 6.2,
      },
      evaluations: { running: 1, failed: 0 },
      s3Deliveries: { pending: 0, failed: 1 },
      asOf: '2026-12-06T12:00:00Z',
    });

    render(
      <AuthProvider>
        <MemoryRouter>
          <IndicatorsPage />
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText('4.5 j')).toBeInTheDocument();
    });
    expect(screen.getByText(/Hors compléments/i)).toBeInTheDocument();
    expect(screen.getByText('Certifié')).toBeInTheDocument();
    expect(screen.getByText('6.2 j')).toBeInTheDocument();
  });
});
