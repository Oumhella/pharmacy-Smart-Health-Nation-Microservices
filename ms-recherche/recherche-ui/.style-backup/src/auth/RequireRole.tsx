import { Outlet } from "react-router-dom";
import { getRoles, type Role } from "./token";

/** Masque un espace si le rôle manque. Ne remplace pas les contrôles côté backend. */
export default function RequireRole({ role }: { role: Role }) {
  // TODO : retirer le contournement dev une fois l'intégration INS en place.
  const allowed = import.meta.env.DEV || getRoles().includes(role);
  return allowed ? <Outlet /> : <p className="error">Accès refusé : rôle {role} requis.</p>;
}
