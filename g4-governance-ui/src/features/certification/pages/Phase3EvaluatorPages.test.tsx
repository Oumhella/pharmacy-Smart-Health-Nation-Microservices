import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../../../shared/auth/AuthContext';
import { s2Api } from '../api/s2Api';
import type { DossierDetail, EvaluationItem, TestSetItem } from '../types';
import { DossierDetailPage } from './DossierDetailPage';
import { EvaluationPage } from './EvaluationPage';
import { EvaluatorQueuePage } from './EvaluatorQueuePage';
import { TestSetsPage } from './TestSetsPage';

function fakeJwt(payload: Record<string, unknown>): string {
  const encode = (obj: Record<string, unknown>) =>
    btoa(JSON.stringify(obj)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode(payload)}.sig`;
}

function setEvaluatorToken() {
  window.sessionStorage.setItem(
    'token',
    fakeJwt({ uid: 'u-eval-01', roles: ['AGENT_AGENCE'], exp: Math.floor(Date.now() / 1000) + 3600 }),
  );
}

const SAMPLE_TEST_SET: TestSetItem = {
  id: 'ts-1',
  name: 'Jeu scellé rétino T4',
  description: 'Cohortes CHU',
  taskType: 'binary-classification',
  recordCount: 250,
  subgroupAttributes: ['sex', 'age_band'],
  sha256: 'deadbeef1234567890abcdef',
  createdAt: '2026-12-01T10:00:00Z',
  retiredAt: null,
};

function makeDossierDetail(overrides: Partial<DossierDetail> = {}): DossierDetail {
  return {
    id: '11111111-1111-1111-1111-111111111111',
    type: 'INITIAL',
    status: 'SUBMITTED',
    aiId: 'ai-7f3a21',
    aiVersion: '2.1.0',
    riskClass: 'HIGH',
    aiName: 'RetinaScan DX',
    organization: 'CHU Ibn Sina',
    publicSector: true,
    certificationRequired: true,
    openedAt: '2026-12-06T10:00:00Z',
    submittedAt: '2026-12-06T10:30:00Z',
    closedAt: null,
    updatedAt: '2026-12-06T10:30:00Z',
    assignedEvaluatorUid: null,
    complementRound: 0,
    version: 1,
    previousDossierId: null,
    predictionEndpointUrl: 'https://model.hospital.ma/predict',
    documents: [],
    complementRequests: [],
    history: [],
    decisions: [],
    ...overrides,
  };
}

describe('Phase 3 Evaluator Pages', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    window.localStorage.clear();
    setEvaluatorToken();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('EvaluatorQueuePage lists dossiers and filters assigned ones', async () => {
    const listSpy = vi.spyOn(s2Api, 'listStaffDossiers').mockResolvedValue({
      content: [
        {
          id: 'dos-1',
          type: 'INITIAL',
          status: 'SUBMITTED',
          aiId: 'ai-7f3a21',
          aiName: 'RetinaScan DX',
          organization: 'CHU Ibn Sina',
          riskClass: 'HIGH',
          openedAt: '2026-12-06T10:00:00Z',
          submittedAt: '2026-12-06T10:30:00Z',
          updatedAt: '2026-12-06T10:30:00Z',
          assignedEvaluatorUid: null,
        },
      ],
      page: 0,
      size: 10,
      totalElements: 1,
    });

    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/review']}>
          <EvaluatorQueuePage />
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText('RetinaScan DX')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Mes dossiers assignés/i }));

    await waitFor(() => {
      expect(listSpy).toHaveBeenLastCalledWith(
        expect.objectContaining({ assignedTo: 'u-eval-01', status: '' }),
        expect.any(String),
      );
    });
  });

  it('DossierDetailPage lets evaluator claim, request complement, and accept dossier', async () => {
    const detailSpy = vi
      .spyOn(s2Api, 'getDossierDetail')
      .mockResolvedValueOnce(makeDossierDetail({ status: 'SUBMITTED' }))
      .mockResolvedValueOnce(
        makeDossierDetail({ status: 'UNDER_REVIEW', assignedEvaluatorUid: 'u-eval-01' }),
      )
      .mockResolvedValueOnce(
        makeDossierDetail({ status: 'UNDER_REVIEW', assignedEvaluatorUid: 'u-eval-01' }),
      )
      .mockResolvedValue(
        makeDossierDetail({ status: 'IN_EVALUATION', assignedEvaluatorUid: 'u-eval-01' }),
      );

    const claimSpy = vi.spyOn(s2Api, 'claimDossier').mockResolvedValue({
      id: '11111111-1111-1111-1111-111111111111',
      type: 'INITIAL',
      status: 'UNDER_REVIEW',
      aiId: 'ai-7f3a21',
      aiVersion: '2.1.0',
      riskClass: 'HIGH',
      aiName: 'RetinaScan DX',
      organization: 'CHU Ibn Sina',
      publicSector: true,
      certificationRequired: true,
      openedAt: '2026-12-06T10:00:00Z',
      version: 2,
    });
    const compSpy = vi.spyOn(s2Api, 'requestComplement').mockResolvedValue({
      id: 'comp-1',
      dossierId: '11111111-1111-1111-1111-111111111111',
      message: 'Précisez la cohorte de validation.',
      round: 1,
      requestedAt: '2026-12-06T11:00:00Z',
      dueAt: '2026-12-20T11:00:00Z',
      answeredAt: null,
    });
    const acceptSpy = vi.spyOn(s2Api, 'acceptDossier').mockResolvedValue({
      id: '11111111-1111-1111-1111-111111111111',
      type: 'INITIAL',
      status: 'IN_EVALUATION',
      aiId: 'ai-7f3a21',
      aiVersion: '2.1.0',
      riskClass: 'HIGH',
      aiName: 'RetinaScan DX',
      organization: 'CHU Ibn Sina',
      publicSector: true,
      certificationRequired: true,
      openedAt: '2026-12-06T10:00:00Z',
      version: 3,
    });

    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/dossiers/11111111-1111-1111-1111-111111111111']}>
          <Routes>
            <Route path="/certification/dossiers/:id" element={<DossierDetailPage />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Prendre en charge/i })).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: /Prendre en charge/i }));

    await waitFor(() => {
      expect(claimSpy).toHaveBeenCalledWith('11111111-1111-1111-1111-111111111111', expect.any(String));
      expect(screen.getByLabelText(/Message au chercheur/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/Message au chercheur/i), {
      target: { value: 'Précisez la cohorte de validation.' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Demander un complément/i }));

    await waitFor(() => {
      expect(compSpy).toHaveBeenCalledWith(
        '11111111-1111-1111-1111-111111111111',
        'Précisez la cohorte de validation.',
        expect.any(String),
      );
    });

    fireEvent.click(screen.getByRole('button', { name: /Accepter pour évaluation/i }));

    await waitFor(() => {
      expect(acceptSpy).toHaveBeenCalledWith('11111111-1111-1111-1111-111111111111', expect.any(String));
      expect(detailSpy).toHaveBeenCalledTimes(4);
    });
  });

  it('TestSetsPage lists, uploads, and retires sealed test sets', async () => {
    vi.spyOn(s2Api, 'listTestSets').mockResolvedValue([SAMPLE_TEST_SET]);
    const uploadSpy = vi.spyOn(s2Api, 'uploadTestSet').mockResolvedValue({
      ...SAMPLE_TEST_SET,
      id: 'ts-2',
      name: 'Nouveau jeu',
    });
    const retireSpy = vi.spyOn(s2Api, 'retireTestSet').mockResolvedValue({
      ...SAMPLE_TEST_SET,
      retiredAt: '2026-12-06T12:00:00Z',
    });

    render(
      <AuthProvider>
        <MemoryRouter>
          <TestSetsPage />
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText('Jeu scellé rétino T4')).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/Nom du jeu/i), { target: { value: 'Nouveau jeu' } });
    const file = new File(['a,b\n1,0\n'], 'dataset.csv', { type: 'text/csv' });
    fireEvent.change(screen.getByLabelText(/Fichier du jeu scellé/i), { target: { files: [file] } });
    fireEvent.click(screen.getByRole('button', { name: /Déposer le jeu scellé/i }));

    await waitFor(() => {
      expect(uploadSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          name: 'Nouveau jeu',
          taskType: 'binary-classification',
          recordCount: 100,
          subgroupAttributes: ['sex', 'age_band'],
        }),
        expect.any(String),
      );
    });

    fireEvent.click(screen.getByRole('button', { name: /^Retirer$/i }));
    fireEvent.click(screen.getByRole('button', { name: /^Confirmer$/i }));

    await waitFor(() => {
      expect(retireSpy).toHaveBeenCalledWith('ts-1', expect.any(String));
    });
  });

  it('EvaluationPage runs Option A manual flow and supports Option B retry', async () => {
    vi.spyOn(s2Api, 'getDossierDetail').mockResolvedValue(
      makeDossierDetail({ status: 'IN_EVALUATION', assignedEvaluatorUid: 'u-eval-01' }),
    );
    vi.spyOn(s2Api, 'listTestSets').mockResolvedValue([SAMPLE_TEST_SET]);

    const completedManualEval: EvaluationItem = {
      id: 'eval-1',
      dossierId: '11111111-1111-1111-1111-111111111111',
      testSetId: 'ts-1',
      mode: 'MANUAL',
      status: 'COMPLETED',
      riskClass: 'HIGH',
      startedAt: '2026-12-06T11:00:00Z',
      completedAt: '2026-12-06T11:05:00Z',
      finalizedAt: null,
      metrics: { sensitivity: 0.92, specificity: 0.9 },
      bias: { attribute: 'sex', maxGap: 0.03, groups: { F: { sensitivity: 0.91 } } },
      robustness: { perturbation: 'gaussian_noise_5pct', drop: 0.02 },
      notes: 'Ras',
      errorMessage: null,
      thresholdChecks: [
        { criterion: 'minSensitivity', threshold: 0.9, value: 0.92, passed: true },
      ],
      allThresholdsMet: true,
    };

    const failedAutomatedEval: EvaluationItem = {
      id: 'eval-2',
      dossierId: '11111111-1111-1111-1111-111111111111',
      testSetId: 'ts-1',
      mode: 'AUTOMATED',
      status: 'FAILED',
      riskClass: 'HIGH',
      startedAt: '2026-12-06T10:50:00Z',
      completedAt: null,
      finalizedAt: null,
      metrics: null,
      bias: null,
      robustness: null,
      notes: null,
      errorMessage: 'Timeout endpoint 504',
      thresholdChecks: null,
      allThresholdsMet: null,
    };

    vi.spyOn(s2Api, 'listDossierEvaluations').mockResolvedValue([completedManualEval, failedAutomatedEval]);
    const manualSpy = vi.spyOn(s2Api, 'enterManualResults').mockResolvedValue(completedManualEval);
    const finalizeSpy = vi.spyOn(s2Api, 'finalizeEvaluation').mockResolvedValue({
      ...completedManualEval,
      status: 'FINALIZED',
      finalizedAt: '2026-12-06T11:10:00Z',
    });
    const retrySpy = vi.spyOn(s2Api, 'retryEvaluation').mockResolvedValue({
      ...failedAutomatedEval,
      status: 'RUNNING',
      errorMessage: null,
    });

    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/dossiers/11111111-1111-1111-1111-111111111111/evaluation']}>
          <Routes>
            <Route path="/certification/dossiers/:id/evaluation" element={<EvaluationPage />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText(/Indicateurs de seuils/i)).toBeInTheDocument();
      expect(screen.getByText(/Timeout endpoint 504/i)).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Enregistrer les résultats/i }));
    await waitFor(() => {
      expect(manualSpy).toHaveBeenCalledWith(
        'eval-1',
        expect.objectContaining({
          metrics: expect.objectContaining({ sensitivity: 0.92, specificity: 0.9 }),
        }),
        expect.any(String),
      );
    });

    fireEvent.click(screen.getByRole('button', { name: /Finaliser le rapport/i }));
    await waitFor(() => {
      expect(finalizeSpy).toHaveBeenCalledWith('eval-1', expect.any(String));
    });

    fireEvent.click(screen.getByRole('button', { name: /Relancer l’évaluation/i }));
    await waitFor(() => {
      expect(retrySpy).toHaveBeenCalledWith('eval-2', expect.any(String));
    });
  });
});
