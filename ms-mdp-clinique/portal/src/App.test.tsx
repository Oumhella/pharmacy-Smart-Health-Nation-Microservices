import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Navigate, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { Navbar } from './components/Navbar';
import { DossierPage } from './pages/DossierPage';
import { ConsentPage } from './pages/ConsentPage';

function makeJwt(payload: Record<string, unknown>): string {
  const encoded = btoa(JSON.stringify(payload))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '');
  return `header.${encoded}.sig`;
}

function renderAt(route: string) {
  return render(
    <MemoryRouter initialEntries={[route]}>
      <Navbar />
      <Routes>
        <Route path="/dossier" element={<DossierPage />} />
        <Route path="/consent" element={<ConsentPage />} />
        <Route path="*" element={<Navigate to="/dossier" replace />} />
      </Routes>
    </MemoryRouter>
  );
}

describe('Portal Phase 4b', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    window.history.replaceState({}, '', '/');
    window.sessionStorage?.clear();
  });

  it('automatically loads and renders the $everything dossier bundle from URL token', async () => {
    const jwt = makeJwt({ sub: 'pat-001', ins: 'INS-0000000001', roles: ['PATIENT'] });
    window.history.replaceState({}, '', `/dossier?token=${jwt}`);

    const mockBundle = {
      resourceType: 'Bundle',
      type: 'collection',
      entry: [
        {
          resource: {
            resourceType: 'Patient',
            id: 'pat-001',
            identifier: [{ use: 'official', system: 'urn:ma:ins', value: 'INS-0000000001' }],
            name: [{ family: 'Alaoui', given: ['Salma'] }],
            gender: 'female',
            birthDate: '1990-05-14',
          },
        },
        {
          resource: {
            resourceType: 'Organization',
            id: 'CHU-RAB-01',
            name: 'CHU Ibn Sina Rabat',
          },
        },
        {
          resource: {
            resourceType: 'Condition',
            id: 'cond-pat001-01',
            category: [{ coding: [{ code: 'problem-list-item' }] }],
            code: { coding: [{ code: 'I10' }], text: 'Hypertension artérielle' },
          },
        },
        {
          resource: {
            resourceType: 'AllergyIntolerance',
            id: 'all-pat001-01',
            criticality: 'high',
            code: { text: 'Pénicilline' },
          },
        },
        {
          resource: {
            resourceType: 'Encounter',
            id: 'cons-042',
            status: 'finished',
            class: { code: 'AMB' },
            type: [{ text: 'Consultation de médecine générale' }],
            serviceProvider: { reference: 'Organization/CHU-RAB-01' },
            period: { start: '2026-11-20T09:00:00+01:00' },
          },
        },
        {
          resource: {
            resourceType: 'DocumentReference',
            id: 'doc-cons042-01',
            description: 'Bilan sanguin',
            content: [
              {
                attachment: {
                  contentType: 'application/pdf',
                  url: '/fhir/v1/mdp/files/patient-001/consult-042/bilan.pdf',
                },
              },
            ],
            context: { encounter: [{ reference: 'Encounter/cons-042' }] },
          },
        },
      ],
    };

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => mockBundle,
    });
    vi.stubGlobal('fetch', fetchMock);

    renderAt('/dossier');

    await waitFor(() => expect(screen.getByText('Salma Alaoui')).toBeInTheDocument());
    expect(screen.getByText('Hypertension artérielle')).toBeInTheDocument();
    expect(screen.getByText('Pénicilline')).toBeInTheDocument();
    expect(screen.getByText('Bilan sanguin')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/fhir/v1/mdp/Patient/INS-0000000001/$everything',
      expect.objectContaining({
        headers: expect.objectContaining({ Authorization: `Bearer ${jwt}` }),
      })
    );
  });

  it('toggles research consent via PUT /patient/{ins}/research-consent', async () => {
    const jwt = makeJwt({ sub: 'pat-001', ins: 'INS-0000000001', roles: ['PATIENT'] });
    window.history.replaceState({}, '', `/consent?token=${jwt}`);

    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      json: async () => ({ ins: 'INS-0000000001', granted: true }),
    });
    vi.stubGlobal('fetch', fetchMock);

    renderAt('/consent');
    fireEvent.click(screen.getByLabelText('Consentement à la recherche'));

    await waitFor(() =>
      expect(screen.getByText(/Consentement activé/i)).toBeInTheDocument()
    );
    expect(fetchMock).toHaveBeenCalledWith(
      '/fhir/v1/mdp/patient/INS-0000000001/research-consent',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({ granted: true }),
      })
    );
  });

  it('shows unauthenticated notice when no token is present', () => {
    renderAt('/unknown');
    expect(screen.getByText('Mon Dossier Médical Partagé')).toBeInTheDocument();
    expect(screen.getByText(/Session non authentifiée/i)).toBeInTheDocument();
  });
});
