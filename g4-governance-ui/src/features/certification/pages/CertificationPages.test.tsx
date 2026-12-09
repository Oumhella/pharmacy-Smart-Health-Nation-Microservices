import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../../../shared/auth/AuthContext';
import { s2Api } from '../api/s2Api';
import type { DossierDetail, RegistryItem } from '../types';
import { DossierDetailPage } from './DossierDetailPage';
import { MyDossiersPage } from './MyDossiersPage';
import { PublicRegistryPage } from './PublicRegistryPage';

function fakeJwt(payload: Record<string, unknown>): string {
  const encode = (obj: Record<string, unknown>) =>
    btoa(JSON.stringify(obj)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode(payload)}.sig`;
}

const SAMPLE_REGISTRY_ITEM: RegistryItem = {
  aiId: 'ai-7f3a21',
  certificateNumber: 'CERT-MA-2026-0001',
  name: 'RetinaScan DX',
  version: '2.1.0',
  organization: 'CHU Ibn Sina',
  riskClass: 'HIGH',
  status: 'CERTIFIED',
  certifiedAt: '2026-12-01',
  nextRecertificationAt: '2027-12-01',
  suspendedAt: null,
};

function makeDossierDetail(overrides: Partial<DossierDetail> = {}): DossierDetail {
  return {
    id: '11111111-1111-1111-1111-111111111111',
    type: 'INITIAL',
    status: 'DRAFT',
    aiId: 'ai-7f3a21',
    aiVersion: '2.1.0',
    riskClass: 'HIGH',
    aiName: 'RetinaScan DX',
    organization: 'CHU Ibn Sina',
    publicSector: true,
    certificationRequired: true,
    openedAt: '2026-12-06T10:00:00Z',
    submittedAt: null,
    closedAt: null,
    updatedAt: '2026-12-06T10:00:00Z',
    assignedEvaluatorUid: null,
    complementRound: 0,
    version: 0,
    previousDossierId: null,
    predictionEndpointUrl: null,
    documents: [],
    complementRequests: [],
    history: [{ at: '2026-12-06T10:00:00Z', action: 'DOSSIER_OPENED', from: null, to: 'DRAFT' }],
    decisions: [],
    ...overrides,
  };
}

describe('Phase 1 & 2 Certification Pages', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    window.localStorage.clear();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('PublicRegistryPage loads items, filters, and opens certificate detail modal', async () => {
    const searchSpy = vi.spyOn(s2Api, 'searchPublicRegistry').mockResolvedValue({
      content: [SAMPLE_REGISTRY_ITEM],
      page: 0,
      size: 10,
      totalElements: 1,
    });
    const detailSpy = vi.spyOn(s2Api, 'getPublicRegistryEntry').mockResolvedValue(SAMPLE_REGISTRY_ITEM);

    render(<PublicRegistryPage />);

    await waitFor(() => {
      expect(screen.getByText('RetinaScan DX')).toBeInTheDocument();
    });
    expect(screen.getByText('CERT-MA-2026-0001')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Fiche' }));

    await waitFor(() => {
      expect(detailSpy).toHaveBeenCalledWith('ai-7f3a21');
      expect(screen.getByRole('dialog')).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText('Recherche'), { target: { value: 'Retina' } });
    fireEvent.click(screen.getByRole('button', { name: /Filtrer/i }));

    await waitFor(() => {
      expect(searchSpy).toHaveBeenLastCalledWith(expect.objectContaining({ q: 'Retina', page: 0 }));
    });
  });

  it('MyDossiersPage pre-fills aiId from query string and opens dossier', async () => {
    window.sessionStorage.setItem(
      'token',
      fakeJwt({ uid: 'u-1042', roles: ['CHERCHEUR'], exp: Math.floor(Date.now() / 1000) + 3600 }),
    );
    vi.spyOn(s2Api, 'listMyDossiers').mockResolvedValue({
      content: [],
      page: 0,
      size: 10,
      totalElements: 0,
    });
    const openSpy = vi.spyOn(s2Api, 'openDossier').mockResolvedValue({
      id: '22222222-2222-2222-2222-222222222222',
      type: 'INITIAL',
      status: 'DRAFT',
      aiId: 'ai-7f3a21',
      aiVersion: '2.1.0',
      riskClass: 'HIGH',
      aiName: 'RetinaScan DX',
      organization: 'CHU Ibn Sina',
      publicSector: true,
      certificationRequired: true,
      openedAt: '2026-12-06T10:00:00Z',
      version: 0,
    });

    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/dossiers/mine?aiId=ai-7f3a21']}>
          <Routes>
            <Route path="/certification/dossiers/mine" element={<MyDossiersPage />} />
            <Route path="/certification/dossiers/:id" element={<div>Dossier ouvert</div>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );

    const input = screen.getByLabelText(/Identifiant du système/i) as HTMLInputElement;
    expect(input.value).toBe('ai-7f3a21');

    fireEvent.click(screen.getByRole('button', { name: /Ouvrir le dossier/i }));

    await waitFor(() => {
      expect(openSpy).toHaveBeenCalledWith('ai-7f3a21', expect.any(String));
      expect(screen.getByText('Dossier ouvert')).toBeInTheDocument();
    });
  });

  it('DossierDetailPage enforces completeness before submit and handles complement response + endpoint', async () => {
    window.sessionStorage.setItem(
      'token',
      fakeJwt({ uid: 'u-1042', roles: ['CHERCHEUR'], exp: Math.floor(Date.now() / 1000) + 3600 }),
    );

    const incompleteDetail = makeDossierDetail({
      documents: [
        {
          id: 'doc-1',
          docType: 'TECHNICAL_DOC',
          fileName: 'spec.pdf',
          contentType: 'application/pdf',
          sizeBytes: 2048,
          sha256: 'abc1234567890def',
          uploadedAt: '2026-12-06T10:05:00Z',
        },
      ],
    });
    const detailSpy = vi.spyOn(s2Api, 'getDossierDetail').mockResolvedValue(incompleteDetail);

    const { unmount } = render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/dossiers/11111111-1111-1111-1111-111111111111']}>
          <Routes>
            <Route path="/certification/dossiers/:id" element={<DossierDetailPage />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );

    await waitFor(() => {
      expect(screen.getByText('RetinaScan DX')).toBeInTheDocument();
    });
    expect(screen.getByText(/Pièces manquantes avant soumission/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Soumettre le dossier/i })).toBeDisabled();
    unmount();

    const complementDetail = makeDossierDetail({
      status: 'COMPLEMENT_REQUESTED',
      complementRound: 1,
      complementRequests: [
        {
          id: 'comp-1',
          dossierId: '11111111-1111-1111-1111-111111111111',
          message: "Merci d'ajouter l'audit complet.",
          round: 1,
          requestedAt: '2026-12-06T11:00:00Z',
          dueAt: '2026-12-20T11:00:00Z',
          answeredAt: null,
        },
      ],
      documents: [
        {
          id: 'doc-1',
          docType: 'TECHNICAL_DOC',
          fileName: 'spec.pdf',
          contentType: 'application/pdf',
          sizeBytes: 2048,
          sha256: 'abc1234567890def',
          uploadedAt: '2026-12-06T10:05:00Z',
        },
        {
          id: 'doc-2',
          docType: 'INTERNAL_TEST_RESULTS',
          fileName: 'tests.csv',
          contentType: 'text/csv',
          sizeBytes: 1024,
          sha256: 'def1234567890abc',
          uploadedAt: '2026-12-06T10:06:00Z',
        },
        {
          id: 'doc-3',
          docType: 'SECURITY_AUDIT',
          fileName: 'audit.pdf',
          contentType: 'application/pdf',
          sizeBytes: 4096,
          sha256: '9991234567890abc',
          uploadedAt: '2026-12-06T10:07:00Z',
        },
      ],
    });
    detailSpy.mockResolvedValue(complementDetail);

    const submitSpy = vi.spyOn(s2Api, 'submitDossier').mockResolvedValue({
      id: complementDetail.id,
      type: 'INITIAL',
      status: 'SUBMITTED',
      aiId: 'ai-7f3a21',
      aiVersion: '2.1.0',
      riskClass: 'HIGH',
      aiName: 'RetinaScan DX',
      organization: 'CHU Ibn Sina',
      publicSector: true,
      certificationRequired: true,
      openedAt: complementDetail.openedAt,
      version: 1,
    });

    const endpointSpy = vi.spyOn(s2Api, 'registerPredictionEndpoint').mockResolvedValue({
      dossierId: complementDetail.id,
      url: 'https://model.hospital.ma/predict',
      apiKeyConfigured: true,
      registeredAt: '2026-12-06T11:30:00Z',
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
      expect(screen.getAllByText(/Merci d'ajouter l'audit complet\./i).length).toBeGreaterThan(0);
    });

    fireEvent.change(screen.getByLabelText(/Réponse au complément demandé/i), {
      target: { value: 'Audit de sécurité ajouté.' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Renvoyer le dossier complété/i }));

    await waitFor(() => {
      expect(submitSpy).toHaveBeenCalledWith(
        '11111111-1111-1111-1111-111111111111',
        expect.any(String),
        'Audit de sécurité ajouté.',
      );
    });

    fireEvent.change(screen.getByLabelText(/URL de prédiction/i), {
      target: { value: 'https://model.hospital.ma/predict' },
    });
    fireEvent.change(screen.getByLabelText(/Clé API/i), {
      target: { value: 'secret-key-123' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Enregistrer l'endpoint/i }));

    await waitFor(() => {
      expect(endpointSpy).toHaveBeenCalledWith(
        '11111111-1111-1111-1111-111111111111',
        { url: 'https://model.hospital.ma/predict', apiKey: 'secret-key-123' },
        expect.any(String),
      );
    });
  });
});
