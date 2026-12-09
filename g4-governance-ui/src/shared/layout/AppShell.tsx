import type { ReactNode } from 'react';
import { NavLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Award,
  BarChart3,
  ClipboardCheck,
  Database,
  FileText,
  FolderKanban,
  Gavel,
  Home,
  LogOut,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-react';
import { DEV_PERSONAS, useAuth } from '../auth/AuthContext';
import { ROLES } from '../auth/jwt';

interface NavItem {
  to: string;
  label: string;
  icon: ReactNode;
  roles?: string[];
}

interface NavSection {
  label: string;
  items: NavItem[];
}

const ICON = 16;

const SECTIONS: NavSection[] = [
  {
    label: 'Mon espace',
    items: [
      {
        to: '/accueil',
        label: 'Accueil · À faire',
        icon: <Home size={ICON} />,
        roles: [ROLES.CHERCHEUR, ROLES.AGENT_AGENCE, ROLES.MEMBRE_COMITE_CERT],
      },
    ],
  },
  {
    label: 'Registre',
    items: [{ to: '/certification/registry', label: 'Registre public', icon: <Award size={ICON} /> }],
  },
  {
    label: 'Espace chercheur',
    items: [
      { to: '/certification/dossiers/mine', label: 'Mes dossiers', icon: <FolderKanban size={ICON} />, roles: [ROLES.CHERCHEUR] },
      { to: '/ai-grc/my-ais', label: 'Mes systèmes d’IA', icon: <FileText size={ICON} />, roles: [ROLES.CHERCHEUR] },
    ],
  },
  {
    label: 'Instruction',
    items: [
      { to: '/certification/review', label: 'Dossiers à instruire', icon: <ClipboardCheck size={ICON} />, roles: [ROLES.AGENT_AGENCE] },
      { to: '/certification/test-sets', label: 'Jeux de test scellés', icon: <Database size={ICON} />, roles: [ROLES.AGENT_AGENCE] },
      { to: '/ai-grc/review', label: 'Classification des risques', icon: <ShieldCheck size={ICON} />, roles: [ROLES.AGENT_AGENCE] },
    ],
  },
  {
    label: 'Comité de certification',
    items: [
      { to: '/certification/decisions', label: 'Décisions', icon: <Gavel size={ICON} />, roles: [ROLES.MEMBRE_COMITE_CERT] },
      { to: '/certification/suspensions', label: 'Incidents et suspensions', icon: <ShieldAlert size={ICON} />, roles: [ROLES.MEMBRE_COMITE_CERT] },
    ],
  },
  {
    label: 'Pilotage',
    items: [
      {
        to: '/certification/indicators',
        label: 'Indicateurs',
        icon: <BarChart3 size={ICON} />,
        roles: [ROLES.AGENT_AGENCE, ROLES.MEMBRE_COMITE_CERT],
      },
    ],
  },
];

const ROLE_LABELS: Record<string, string> = {
  [ROLES.CHERCHEUR]: 'Chercheur',
  [ROLES.AGENT_AGENCE]: 'Évaluateur de l’agence',
  [ROLES.MEMBRE_COMITE_CERT]: 'Membre du comité',
};

function currentSection(pathname: string): string {
  for (const section of SECTIONS) {
    for (const item of section.items) {
      if (pathname === item.to) return `${section.label} · ${item.label}`;
    }
  }
  if (pathname.endsWith('/evaluation')) return 'Instruction · Évaluation du dossier';
  if (pathname.startsWith('/certification/dossiers/')) return 'Dossier de certification';
  return 'Certification des dispositifs médicaux d’IA';
}

export function AppShell({ children }: { children: ReactNode }) {
  const { user, activeDevPersonaId, authError, switching, hasAnyRole, switchDevPersona, logout } = useAuth();
  const { pathname } = useLocation();
  const navigate = useNavigate();

  // Changing profile lands on that profile's task board instead of a page it may not be allowed to see.
  async function changePersona(personaId: string) {
    await switchDevPersona(personaId);
    navigate(personaId === 'public' ? '/certification/registry' : '/accueil');
  }

  function handleLogout() {
    logout();
    navigate('/certification/registry');
  }

  const sections = SECTIONS.map((section) => ({
    ...section,
    items: section.items.filter((item) => !item.roles || hasAnyRole(...item.roles)),
  })).filter((section) => section.items.length > 0);

  const roleLabel = user ? user.roles.map((r) => ROLE_LABELS[r] ?? r).join(' · ') || 'Aucun rôle' : '';

  return (
    <div className="app-root">
      <aside className="sidebar">
        <NavLink to="/" className="brand">
          <span className="brand-mark" aria-hidden="true">DM</span>
          <span>
            <span className="brand-title">Certification DM-IA</span>
            <span className="brand-sub">Maroc Smart Health Nation</span>
          </span>
        </NavLink>

        <nav className="nav-bar" aria-label="Navigation principale">
          {sections.map((section) => (
            <div className="nav-group" key={section.label}>
              <span className="nav-group-label">{section.label}</span>
              {section.items.map((item) => (
                <NavLink
                  key={item.to}
                  to={item.to}
                  className={({ isActive }) => (isActive ? 'nav-link active' : 'nav-link')}
                >
                  {item.icon}
                  {item.label}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>

        <div className="sidebar-footer">
          Gouvernance et certification des IA médicales
          <br />
          Groupe G4
        </div>
      </aside>

      <div className="workspace">
        <header className="topbar">
          <div className="topbar-inner">
            <span className="topbar-context">
              <strong>{currentSection(pathname)}</strong>
            </span>

            <div className="auth-controls">
              {user ? (
                <div className="user-chip">
                  <span className="user-avatar" aria-hidden="true">
                    {user.uid.replace(/[^a-z0-9]/gi, '').slice(0, 2)}
                  </span>
                  <span className="user-meta">
                    <span>{user.uid}</span>
                    <span>{roleLabel}</span>
                  </span>
                </div>
              ) : (
                <span className="badge badge-neutral">Visiteur public</span>
              )}

              {user && (
                <button type="button" className="btn btn-sm" onClick={handleLogout} title="Se déconnecter">
                  <LogOut size={14} />
                  Déconnexion
                </button>
              )}

              {import.meta.env.DEV && (
                <label className="demo-switch">
                  Profil de démonstration
                  <select
                    aria-label="Profil de développement"
                    className="select-input"
                    value={activeDevPersonaId}
                    disabled={switching}
                    onChange={(e) => void changePersona(e.target.value)}
                  >
                    {DEV_PERSONAS.map((persona) => (
                      <option key={persona.id} value={persona.id}>
                        {persona.label}
                      </option>
                    ))}
                    {activeDevPersonaId === 'custom' && <option value="custom">Jeton externe</option>}
                  </select>
                </label>
              )}
            </div>
          </div>
        </header>

        <main className="main-content">
          {authError && <div className="error-banner">{authError}</div>}
          {children}
        </main>

        <footer className="footer">
          <span>Plateforme Maroc Smart Health Nation · Certification des dispositifs médicaux d’IA</span>
          <span>Données publiques du registre réutilisables sans authentification</span>
        </footer>
      </div>
    </div>
  );
}
