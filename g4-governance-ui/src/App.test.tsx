import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AppRoutes } from './App';
import { AuthProvider } from './shared/auth/AuthContext';

function fakeJwt(payload: Record<string, unknown>): string {
  const encode = (obj: Record<string, unknown>) =>
    btoa(JSON.stringify(obj)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode(payload)}.sig`;
}

describe('AppRoutes', () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    window.localStorage.clear();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ content: [], page: 0, size: 10, totalElements: 0 }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renders public registry by default without login', async () => {
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/registry']}>
          <AppRoutes />
        </MemoryRouter>
      </AuthProvider>,
    );

    expect(screen.getByRole('heading', { name: /Registre public des DM-IA certifiés/i })).toBeInTheDocument();
    expect(screen.getByText(/Visiteur public/i)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByText(/Aucun dispositif médical d'IA ne correspond à ces critères/i)).toBeInTheDocument();
    });
  });

  it('blocks researcher route when unauthenticated and allows it for CHERCHEUR', async () => {
    const { unmount } = render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/dossiers/mine']}>
          <AppRoutes />
        </MemoryRouter>
      </AuthProvider>,
    );
    expect(screen.getByText(/Authentification requise/i)).toBeInTheDocument();
    unmount();

    window.sessionStorage.setItem(
      'token',
      fakeJwt({ uid: 'u-1042', roles: ['CHERCHEUR'], exp: Math.floor(Date.now() / 1000) + 3600 }),
    );
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/certification/dossiers/mine']}>
          <AppRoutes />
        </MemoryRouter>
      </AuthProvider>,
    );
    expect(screen.getByRole('heading', { name: /Mes dossiers de certification/i })).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByText(/Vous n'avez encore aucun dossier de certification/i)).toBeInTheDocument();
    });
  });
});
