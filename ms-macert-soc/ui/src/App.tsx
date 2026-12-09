/**
 * maCERT-Santé & SOC (S3, groupe G4) : maquette interactive.
 *
 * Organisation :
 *  - domain.ts   règles et listes de valeurs du contrat (réutilisables telles quelles)
 *  - api.ts      types d'échange et catalogue des endpoints
 *  - data.ts     données de démonstration au format de l'API
 *  - store.tsx   état et actions (une par endpoint)
 *  - ui.tsx, layout.tsx, modales.tsx, pages/*  interface
 */
import type { ReactNode } from "react";
import { Modales } from "./modales";
import { Connexion, ErreurAction, EtatErreur, Refuse } from "./pages/acces";
import { Referents, Sources, SupervisionM2 } from "./pages/admin";
import { Alertes, File, IncidentAnalyste, Soc } from "./pages/analyste";
import { Indicateurs } from "./pages/commun";
import { MesRecommandationsReferent, RecommandationDetail, SuiviRecommandations } from "./pages/recommandations";
import { Confirmation, Declarer, IncidentRssi, MesIncidents, RecommandationsRecues, RssiHome } from "./pages/rssi";
import { Shell } from "./layout";
import { StoreProvider, useStore } from "./store";
import { Icon, Squelette } from "./ui";

function Routeur() {
  const s = useStore();
  if (!s.compte || s.page === "connexion") return <Connexion />;
  if (s.page === "refuse" && !s.espaces.length) return <Refuse />;

  const pages: Record<string, ReactNode> = {
    "rssi-home": <RssiHome />,
    declarer: <Declarer />,
    confirmation: <Confirmation />,
    "mes-incidents": <MesIncidents />,
    "incident-rssi": <IncidentRssi />,
    "mes-recommandations": s.espace === "RSSI" ? <RecommandationsRecues /> : <MesRecommandationsReferent />,
    "reco-detail": <RecommandationDetail />,
    soc: <Soc />,
    file: <File />,
    incident: <IncidentAnalyste />,
    alertes: <Alertes />,
    "suivi-recos": <SuiviRecommandations />,
    indicateurs: <Indicateurs />,
    referents: <Referents />,
    sources: <Sources />,
    "supervision-m2": <SupervisionM2 />,
    refuse: <Refuse />,
  };
  // Chargement lent ou erreur du GET de la page : la coque (navigation) reste affichée.
  const contenu = s.chargement ? (
    <Squelette />
  ) : s.erreurPage ? (
    s.erreurPage.status === 403 ? <Refuse /> : <EtatErreur />
  ) : (
    (pages[s.page] ?? <Refuse />)
  );
  return <Shell>{contenu}</Shell>;
}

function Toast() {
  const s = useStore();
  if (!s.toastState) return null;
  return (
    <div className={`toast toast-${s.toastState.ton}`} role="status" aria-live="polite">
      <Icon name={s.toastState.ton === "success" ? "check" : "alert"} />
      {s.toastState.message}
    </div>
  );
}

export default function App({ modeReel }: { modeReel?: boolean }) {
  return (
    <StoreProvider modeReel={modeReel}>
      <Routeur />
      <Modales />
      <ErreurAction />
      <Toast />
    </StoreProvider>
  );
}
