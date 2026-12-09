import { Navigate, Route, Routes } from "react-router-dom";
import Layout from "./components/layout/Layout";
import RequireRole from "./auth/RequireRole";

// Espace Chercheur — Personne 1 (projets) et Personne 3 (cohortes, extraction, registres)
import ChercheurAccueilPage from "./pages/chercheur/ChercheurAccueilPage";
import SoumissionProjetPage from "./pages/chercheur/SoumissionProjetPage";
import SuiviProjetsPage from "./pages/chercheur/SuiviProjetsPage";
import ProjetDetailPage from "./pages/chercheur/ProjetDetailPage";
import CohortesPage from "./pages/chercheur/CohortesPage";
import ExtractionPage from "./pages/chercheur/ExtractionPage";
import RegistresPage from "./pages/chercheur/RegistresPage";

// Espace Comité — Personne 2
import ComiteAccueilPage from "./pages/comite/ComiteAccueilPage";
import DemandesPage from "./pages/comite/DemandesPage";
import DemandeDetailPage from "./pages/comite/DemandeDetailPage";
import DecisionPage from "./pages/comite/DecisionPage";

// La page de casting (choix des espaces) vit dans space-selector-ui : elle redirige vers /chercheur ou /comite.
export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/chercheur" element={<RequireRole role="CHERCHEUR" />}>
          <Route index element={<ChercheurAccueilPage />} />
          <Route path="projets/nouveau" element={<SoumissionProjetPage />} />
          <Route path="projets" element={<SuiviProjetsPage />} />
          <Route path="projets/:id" element={<ProjetDetailPage />} />
          <Route path="cohortes" element={<CohortesPage />} />
          <Route path="extraction" element={<ExtractionPage />} />
          <Route path="registres" element={<RegistresPage />} />
        </Route>

        <Route path="/comite" element={<RequireRole role="COMITE_RECHERCHE" />}>
          <Route index element={<ComiteAccueilPage />} />
          <Route path="demandes" element={<DemandesPage />} />
          <Route path="demandes/:id" element={<DemandeDetailPage />} />
          <Route path="demandes/:id/decision" element={<DecisionPage />} />
        </Route>

        <Route path="*" element={<Navigate to="/comite" replace />} />
      </Route>
    </Routes>
  );
}
