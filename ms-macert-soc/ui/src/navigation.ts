/** Pages de chaque espace, pages communes, page d'accueil et GET principal de chaque page. */
import type { Espace } from "./domain";

export const PAGES: Record<Espace, string[]> = {
  RSSI: ["rssi-home", "declarer", "confirmation", "mes-incidents", "incident-rssi", "mes-recommandations", "reco-detail", "indicateurs"],
  ANALYSTE: ["soc", "file", "incident", "alertes", "suivi-recos", "indicateurs"],
  REFERENT: ["mes-recommandations", "reco-detail"],
  ADMIN: ["referents", "sources", "supervision-m2", "indicateurs"],
};

export const COMMUNES = ["refuse"];

export const ACCUEIL: Record<Espace, string> = { RSSI: "rssi-home", ANALYSTE: "soc", REFERENT: "mes-recommandations", ADMIN: "referents" };

/** GET appelé par chaque page (voir la note développeur de la page). */
export const CHEMIN_PAGE: Record<string, string> = {
  "rssi-home": "/indicateurs",
  "mes-incidents": "/incidents",
  "mes-recommandations": "/recommandations",
  soc: "/indicateurs",
  file: "/incidents?statut=DECLARE&sort=priorite",
  alertes: "/evenements",
  "suivi-recos": "/recommandations?en_retard=true",
  indicateurs: "/indicateurs",
  referents: "/admin/referents",
  sources: "/admin/sources",
  "supervision-m2": "/incidents?m2=true",
};

/** Une page est-elle ouverte à cet espace (sinon : page 403, tracée côté serveur) ? */
export const pageAutorisee = (espace: Espace, page: string) => PAGES[espace].includes(page) || COMMUNES.includes(page);
