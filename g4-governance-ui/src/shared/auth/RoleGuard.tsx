import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Lock } from 'lucide-react';
import { useAuth } from './AuthContext';
import { ROLES } from './jwt';

interface RoleGuardProps {
  roles: string[];
  children: ReactNode;
}

const ROLE_NAMES: Record<string, string> = {
  [ROLES.CHERCHEUR]: 'chercheur',
  [ROLES.AGENT_AGENCE]: 'évaluateur de l’agence',
  [ROLES.MEMBRE_COMITE_CERT]: 'membre du comité de certification',
};

function describeRoles(roles: string[]): string {
  return roles.map((r) => ROLE_NAMES[r] ?? r).join(' ou ');
}

export function RoleGuard({ roles, children }: RoleGuardProps) {
  const { user, hasAnyRole } = useAuth();

  if (user && hasAnyRole(...roles)) {
    return <>{children}</>;
  }

  return (
    <div className="guard card">
      <span className="guard-icon" aria-hidden="true">
        <Lock size={20} />
      </span>
      {!user ? (
        <>
          <h2>Authentification requise</h2>
          <p className="page-subtitle">
            Cette page est réservée aux profils {describeRoles(roles)}. Connectez-vous
            {import.meta.env.DEV ? ' ou choisissez un profil de démonstration en haut de l’écran' : ''} pour continuer.
          </p>
        </>
      ) : (
        <>
          <h2>Accès non autorisé</h2>
          <p className="page-subtitle">
            Votre profil ne permet pas d’ouvrir cette page. Elle est réservée aux profils {describeRoles(roles)}.
          </p>
        </>
      )}
      <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'center', flexWrap: 'wrap' }}>
        <Link to="/" className="btn btn-primary">
          Revenir à l’accueil
        </Link>
        <Link to="/certification/registry" className="btn">
          Consulter le registre public
        </Link>
      </div>
    </div>
  );
}
