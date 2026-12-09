import { Outlet } from "react-router-dom";
import { getRoles, type Role } from "./token";

/** Masque un espace si le rôle manque. Ne remplace pas les contrôles côté backend. */
export default function RequireRole({ role }: { role: Role }) {
  // TODO : retirer le contournement dev une fois l'intégration INS en place.
  const allowed = import.meta.env.DEV || getRoles().includes(role);
  if (allowed) return <Outlet />;
  return (
    <div className="page-section">
      <div className="notice notice-error" role="alert">
        <h2>Accès non autorisé</h2>
        <p>Votre compte ne dispose pas du rôle requis pour accéder à cet espace.</p>
      </div>
    </div>
  );
}
