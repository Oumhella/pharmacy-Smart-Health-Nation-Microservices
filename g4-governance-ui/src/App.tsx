import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider, useAuth } from './shared/auth/AuthContext';
import { HomePage } from './features/certification/pages/HomePage';
import { ROLES } from './shared/auth/jwt';
import { RoleGuard } from './shared/auth/RoleGuard';
import { AppShell } from './shared/layout/AppShell';
import { CommitteeQueuePage } from './features/certification/pages/CommitteeQueuePage';
import { DossierDetailPage } from './features/certification/pages/DossierDetailPage';
import { EvaluationPage } from './features/certification/pages/EvaluationPage';
import { EvaluatorQueuePage } from './features/certification/pages/EvaluatorQueuePage';
import { IndicatorsPage } from './features/certification/pages/IndicatorsPage';
import { MyDossiersPage } from './features/certification/pages/MyDossiersPage';
import { PublicRegistryPage } from './features/certification/pages/PublicRegistryPage';
import { SuspensionCasesPage } from './features/certification/pages/SuspensionCasesPage';
import { TestSetsPage } from './features/certification/pages/TestSetsPage';
import { AiGrcPlaceholderPage } from './features/ai-grc/pages/AiGrcPlaceholderPage';

/** Signed-in users land on their task board; visitors on the public registry. */
function StartPage() {
  const { user } = useAuth();
  return <Navigate to={user ? '/accueil' : '/certification/registry'} replace />;
}

export function AppRoutes() {
  return (
    <AppShell>
      <Routes>
        <Route path="/" element={<StartPage />} />
        <Route
          path="/accueil"
          element={
            <RoleGuard roles={[ROLES.CHERCHEUR, ROLES.AGENT_AGENCE, ROLES.MEMBRE_COMITE_CERT]}>
              <HomePage />
            </RoleGuard>
          }
        />

        {/* S2 — Public */}
        <Route path="/certification/registry" element={<PublicRegistryPage />} />

        {/* S2 — Researcher */}
        <Route
          path="/certification/dossiers/mine"
          element={
            <RoleGuard roles={[ROLES.CHERCHEUR]}>
              <MyDossiersPage />
            </RoleGuard>
          }
        />
        <Route
          path="/certification/dossiers/:id"
          element={
            <RoleGuard roles={[ROLES.CHERCHEUR, ROLES.AGENT_AGENCE, ROLES.MEMBRE_COMITE_CERT]}>
              <DossierDetailPage />
            </RoleGuard>
          }
        />

        {/* S2 — Evaluator */}
        <Route
          path="/certification/review"
          element={
            <RoleGuard roles={[ROLES.AGENT_AGENCE]}>
              <EvaluatorQueuePage />
            </RoleGuard>
          }
        />
        <Route
          path="/certification/test-sets"
          element={
            <RoleGuard roles={[ROLES.AGENT_AGENCE]}>
              <TestSetsPage />
            </RoleGuard>
          }
        />
        <Route
          path="/certification/dossiers/:id/evaluation"
          element={
            <RoleGuard roles={[ROLES.AGENT_AGENCE]}>
              <EvaluationPage />
            </RoleGuard>
          }
        />

        {/* S2 — Committee & Indicators */}
        <Route
          path="/certification/decisions"
          element={
            <RoleGuard roles={[ROLES.MEMBRE_COMITE_CERT]}>
              <CommitteeQueuePage />
            </RoleGuard>
          }
        />
        <Route
          path="/certification/suspensions"
          element={
            <RoleGuard roles={[ROLES.MEMBRE_COMITE_CERT]}>
              <SuspensionCasesPage />
            </RoleGuard>
          }
        />
        <Route
          path="/certification/indicators"
          element={
            <RoleGuard roles={[ROLES.AGENT_AGENCE, ROLES.MEMBRE_COMITE_CERT]}>
              <IndicatorsPage />
            </RoleGuard>
          }
        />

        {/* S1 — AI-GRC (isolated module) */}
        <Route
          path="/ai-grc/my-ais"
          element={
            <RoleGuard roles={[ROLES.CHERCHEUR]}>
              <AiGrcPlaceholderPage
                title="Mes systèmes d’IA"
                description="Déclaration des systèmes d’IA et analyse d’impact."
              />
            </RoleGuard>
          }
        />
        <Route
          path="/ai-grc/review"
          element={
            <RoleGuard roles={[ROLES.AGENT_AGENCE]}>
              <AiGrcPlaceholderPage
                title="Classification des risques"
                description="Validation de la classe de risque des systèmes d’IA déclarés."
              />
            </RoleGuard>
          }
        />

        <Route path="*" element={<StartPage />} />
      </Routes>
    </AppShell>
  );
}

export function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <AppRoutes />
      </BrowserRouter>
    </AuthProvider>
  );
}

export default App;
