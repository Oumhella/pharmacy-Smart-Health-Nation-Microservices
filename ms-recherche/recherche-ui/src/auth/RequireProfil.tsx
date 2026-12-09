import { useEffect, useState } from "react";
import { Navigate, Outlet, useLocation } from "react-router-dom";
import { getMonProfil } from "../api/chercheur";
import { ApiError } from "../api/client";
import { Chargement } from "../components/ui/Etats";

type Etat = "chargement" | "profil_ok" | "profil_manquant" | "erreur";

/**
 * Vérifie à chaque accès à l'espace Chercheur que le profil professionnel existe.
 *
 * - Si GET /profil retourne 200 → laisse passer (Outlet).
 * - Si GET /profil retourne 404 → redirige vers /chercheur/profil (formulaire de création).
 * - Si erreur réseau/autre → laisse passer (ne bloque pas pour une raison technique).
 *
 * La page /chercheur/profil elle-même est exclue pour éviter une boucle infinie.
 */
export default function RequireProfil() {
  const [etat, setEtat] = useState<Etat>("chargement");
  const location = useLocation();

  // Si on est déjà sur la page profil, ne pas vérifier (évite la boucle)
  const surPageProfil = location.pathname === "/chercheur/profil";

  useEffect(() => {
    if (surPageProfil) {
      setEtat("profil_ok");
      return;
    }
    getMonProfil()
      .then(() => setEtat("profil_ok"))
      .catch((err) => {
        if (err instanceof ApiError && err.status === 404) {
          setEtat("profil_manquant");
        } else {
          // Erreur réseau ou autre : on laisse passer pour ne pas bloquer
          setEtat("profil_ok");
        }
      });
  }, [surPageProfil]);

  if (etat === "chargement") {
    return (
      <div style={{ padding: "4rem" }}>
        <Chargement message="Vérification de votre profil…" />
      </div>
    );
  }

  if (etat === "profil_manquant") {
    return <Navigate to="/chercheur/profil" replace state={{ from: location }} />;
  }

  return <Outlet />;
}
