/**
 * Règles métier de S3 (maCERT-Santé & SOC), recopiées du contrat
 * doc/g4-ms-macert-soc-integration.md (v2.4) et doc/payloads/g4-ms-macert-soc.json.
 *
 * Ce fichier ne dépend ni de React ni de l'interface : il est réutilisable tel quel
 * dans le front définitif, et sert de référence pour les tests côté Java.
 */

/* ------------------------------------------------------------------ */
/* Listes de valeurs (§18)                                             */
/* ------------------------------------------------------------------ */

export const GRAVITES = ["FAIBLE", "MOYEN", "GRAVE", "CRITIQUE"] as const;
export type Gravite = (typeof GRAVITES)[number];
export const GRAVITE_LIBELLE: Record<Gravite, string> = {
  FAIBLE: "Faible",
  MOYEN: "Moyen",
  GRAVE: "Grave",
  CRITIQUE: "Critique",
};
/** Classe CSS de la pastille de gravité (icône + texte + couleur). */
export const GRAVITE_TON: Record<Gravite, string> = {
  FAIBLE: "low",
  MOYEN: "medium",
  GRAVE: "high",
  CRITIQUE: "critical",
};

export const STATUTS_INCIDENT = [
  "DECLARE",
  "QUALIFIE",
  "EN_TRAITEMENT",
  "EN_ATTENTE_CONFIRMATION",
  "CLOS",
  "FAUSSE_ALERTE",
] as const;
export type StatutIncident = (typeof STATUTS_INCIDENT)[number];
export const STATUT_LIBELLE: Record<StatutIncident, string> = {
  DECLARE: "Déclaré",
  QUALIFIE: "Qualifié",
  EN_TRAITEMENT: "En traitement",
  EN_ATTENTE_CONFIRMATION: "En attente de confirmation",
  CLOS: "Clos",
  FAUSSE_ALERTE: "Fausse alerte",
};
export const STATUT_TON: Record<StatutIncident, string> = {
  DECLARE: "blue",
  QUALIFIE: "violet",
  EN_TRAITEMENT: "amber",
  EN_ATTENTE_CONFIRMATION: "cyan",
  CLOS: "green",
  FAUSSE_ALERTE: "gray",
};

export const TYPES_INCIDENT = [
  "CYBERATTAQUE",
  "RANCONGICIEL",
  "FUITE_DONNEES",
  "COMPTE_COMPROMIS",
  "INDISPONIBILITE",
  "HAMECONNAGE",
  "FAUSSE_ALERTE_PUBLIQUE",
  "INCIDENT_IA",
  "AUTRE",
] as const;
export type TypeIncident = (typeof TYPES_INCIDENT)[number];
export const TYPE_LIBELLE: Record<TypeIncident, string> = {
  CYBERATTAQUE: "Cyberattaque",
  RANCONGICIEL: "Rançongiciel",
  FUITE_DONNEES: "Fuite de données",
  COMPTE_COMPROMIS: "Compte compromis",
  INDISPONIBILITE: "Indisponibilité",
  HAMECONNAGE: "Hameçonnage",
  FAUSSE_ALERTE_PUBLIQUE: "Fausse alerte diffusée au public",
  INCIDENT_IA: "Incident d’IA",
  AUTRE: "Autre",
};

export const GROUPES = ["G1", "G2", "G3", "G4", "G5"] as const;
export type Groupe = (typeof GROUPES)[number];
export const GROUPE_LIBELLE: Record<Groupe, string> = {
  G1: "G1 · Groupe D",
  G2: "G2 · Groupe B",
  G3: "G3 · Groupe A",
  G4: "G4 · nous",
  G5: "G5 · Groupe E",
};

export const STATUTS_RECOMMANDATION = ["A_FAIRE", "CONFIRMEE", "BLOQUEE", "ANNULEE"] as const;
export type StatutRecommandation = (typeof STATUTS_RECOMMANDATION)[number];
export const STATUT_RECO_LIBELLE: Record<StatutRecommandation, string> = {
  A_FAIRE: "À faire",
  CONFIRMEE: "Confirmée",
  BLOQUEE: "Bloquée",
  ANNULEE: "Annulée",
};
export const STATUT_RECO_TON: Record<StatutRecommandation, string> = {
  A_FAIRE: "amber",
  CONFIRMEE: "green",
  BLOQUEE: "red",
  ANNULEE: "gray",
};
export type DestinataireType = "GROUPE" | "ETABLISSEMENT";

export const STATUTS_M2 = ["EN_ATTENTE", "ENVOYE", "ACQUITTE", "ECHEC", "NON_APPLICABLE"] as const;
export type StatutM2 = (typeof STATUTS_M2)[number];
export const STATUT_M2_LIBELLE: Record<StatutM2, string> = {
  EN_ATTENTE: "En attente d’envoi",
  ENVOYE: "Envoyée",
  ACQUITTE: "Accusé de réception reçu",
  ECHEC: "Échec après 10 tentatives",
  NON_APPLICABLE: "Non applicable",
};

export const DECISIONS_S2 = ["EN_EXAMEN", "MAINTENU", "SUSPENDU", "RETIRE"] as const;
export type DecisionS2 = (typeof DECISIONS_S2)[number];
export const DECISION_S2_LIBELLE: Record<DecisionS2, string> = {
  EN_EXAMEN: "En examen par le comité",
  MAINTENU: "Certificat maintenu",
  SUSPENDU: "Certificat suspendu",
  RETIRE: "Certificat retiré",
};

/* ------------------------------------------------------------------ */
/* Porte commune des alertes (§11)                                     */
/* ------------------------------------------------------------------ */

export const SOURCES = {
  "ms-identite-ins": {
    groupe: "G1",
    types: ["ECHECS_CONNEXION", "CONNEXIONS_MASSIVES", "COMPTE_BLOQUE", "JETON_SUSPECT"],
  },
  "ms-ia-fraude": { groupe: "G1", types: ["COMPTE_COMPROMIS", "USURPATION"] },
  "ms-citizen-multilingual": {
    groupe: "G2",
    types: ["FAUSSE_ALERTE_PUBLIQUE", "HAMECONNAGE", "ABUS_PORTAIL"],
  },
  "ms-pharmacy-sentinel": {
    groupe: "G2",
    types: ["ACCES_ANORMAL", "COMPTE_PARTAGE", "DONNEES_FALSIFIEES"],
  },
  "entrepot-omop": { groupe: "G3", types: ["EXPORT_ANORMAL", "ACCES_NON_AUTORISE"] },
  "ms-health-data-exchange": { groupe: "G5", types: ["PARTENAIRE_INCONNU", "ECHANGE_REFUSE"] },
  "ms-mdp-clinique": { groupe: "G4", types: ["ACCES_ANORMAL", "ACCES_HORS_ETABLISSEMENT"] },
} as const satisfies Record<string, { groupe: Groupe; types: readonly string[] }>;
export type SourceService = keyof typeof SOURCES;
/** Sources qui envoient des alertes automatiques : G1 et G4 seulement (V5). Les autres restent dans SOURCES pour lire l'historique. */
export const SOURCES_AUTORISEES = (Object.keys(SOURCES) as SourceService[]).filter((s) => ["G1", "G4"].includes(SOURCES[s].groupe));

/** Sources à afficher à l'analyste : les sources actives par défaut, plus toute source dont des alertes ont été reçues (source réactivée par le super admin). */
export function sourcesAffichees(evenements: { source: string }[]): SourceService[] {
  const recues = new Set(evenements.map((e) => e.source));
  return (Object.keys(SOURCES) as SourceService[]).filter((s) => SOURCES_AUTORISEES.includes(s) || recues.has(s));
}

export type TypeEvenement = (typeof SOURCES)[SourceService]["types"][number];

export const EVENEMENT_LIBELLE: Record<TypeEvenement, string> = {
  ECHECS_CONNEXION: "Échecs de connexion",
  CONNEXIONS_MASSIVES: "Connexions massives",
  COMPTE_BLOQUE: "Compte bloqué",
  JETON_SUSPECT: "Jeton suspect",
  COMPTE_COMPROMIS: "Compte compromis",
  USURPATION: "Usurpation d’identité",
  FAUSSE_ALERTE_PUBLIQUE: "Fausse alerte publique",
  HAMECONNAGE: "Hameçonnage",
  ABUS_PORTAIL: "Abus du portail",
  ACCES_ANORMAL: "Accès anormal",
  COMPTE_PARTAGE: "Compte partagé",
  DONNEES_FALSIFIEES: "Données falsifiées",
  EXPORT_ANORMAL: "Export anormal",
  ACCES_NON_AUTORISE: "Accès non autorisé",
  PARTENAIRE_INCONNU: "Partenaire inconnu",
  ECHANGE_REFUSE: "Échange refusé",
  ACCES_HORS_ETABLISSEMENT: "Accès hors établissement",
};

/** §18.4 : type d'incident créé quand une alerte n'est pas regroupée. */
export const EVENEMENT_VERS_INCIDENT: Record<TypeEvenement, TypeIncident> = {
  ECHECS_CONNEXION: "COMPTE_COMPROMIS",
  CONNEXIONS_MASSIVES: "COMPTE_COMPROMIS",
  COMPTE_BLOQUE: "COMPTE_COMPROMIS",
  JETON_SUSPECT: "COMPTE_COMPROMIS",
  COMPTE_COMPROMIS: "COMPTE_COMPROMIS",
  USURPATION: "COMPTE_COMPROMIS",
  COMPTE_PARTAGE: "COMPTE_COMPROMIS",
  ACCES_ANORMAL: "FUITE_DONNEES",
  ACCES_HORS_ETABLISSEMENT: "FUITE_DONNEES",
  ACCES_NON_AUTORISE: "FUITE_DONNEES",
  EXPORT_ANORMAL: "FUITE_DONNEES",
  FAUSSE_ALERTE_PUBLIQUE: "FAUSSE_ALERTE_PUBLIQUE",
  HAMECONNAGE: "HAMECONNAGE",
  ABUS_PORTAIL: "INDISPONIBILITE",
  PARTENAIRE_INCONNU: "CYBERATTAQUE",
  ECHANGE_REFUSE: "CYBERATTAQUE",
  DONNEES_FALSIFIEES: "CYBERATTAQUE",
};

/** §11.5 : fenêtre de regroupement des alertes. */
export const FENETRE_REGROUPEMENT_MIN = 120;

/* ------------------------------------------------------------------ */
/* Services destinataires de recommandations (§6.1, §12)               */
/* ------------------------------------------------------------------ */

export const SERVICES_DESTINATAIRES: { groupe: Groupe; service: string; source: boolean }[] = [
  { groupe: "G1", service: "ms-identite-ins", source: true },
  { groupe: "G1", service: "ms-ia-fraude", source: true },
  { groupe: "G1", service: "ms-facturation-amo", source: false },
  { groupe: "G2", service: "ms-citizen-multilingual", source: false },
  { groupe: "G2", service: "ms-pharmacy-sentinel", source: false },
  { groupe: "G3", service: "ms-entrepot-omop", source: false },
  { groupe: "G3", service: "ms-recherche", source: false },
  { groupe: "G3", service: "ms-ia-complications", source: false },
  { groupe: "G4", service: "ms-ai-grc", source: false },
  { groupe: "G4", service: "ms-certification-dm-ia", source: false },
  { groupe: "G4", service: "ms-mdp-clinique", source: true },
  { groupe: "G5", service: "ms-health-data-exchange", source: false },
  { groupe: "G5", service: "ms-hospital-discharge", source: false },
  { groupe: "G5", service: "ms-medical-scribe", source: false },
];

/** Codes d'établissement : référence unique = G1 (D20). */
export const ETABLISSEMENTS: Record<string, { nom: string; ville: string }> = {
  CHU_TETOUAN: { nom: "CHU de Tétouan", ville: "Tétouan" },
  CHU_FES: { nom: "CHU Hassan II de Fès", ville: "Fès" },
  CHU_IBN_SINA_RABAT: { nom: "CHU Ibn Sina Rabat", ville: "Rabat" },
  HOPITAL_HASSAN2_AGADIR: { nom: "Hôpital Hassan II Agadir", ville: "Agadir" },
  PHARMACIE_RABAT_014: { nom: "Pharmacie Rabat 014", ville: "Rabat" },
};
export const nomEtablissement = (id?: string | null) =>
  id ? (ETABLISSEMENTS[id]?.nom ?? id) : "National";

/* ------------------------------------------------------------------ */
/* Délais (§9.2, §12.5, §10.2, §9.4)                                   */
/* ------------------------------------------------------------------ */

export const MINUTE = 60_000;

/** Qualification sous 4 h, ou 30 min si critique. */
export const delaiQualificationMin = (g: Gravite) => (g === "CRITIQUE" ? 30 : 240);

/** Échéance par défaut d'une recommandation selon la gravité de l'incident. */
export const ECHEANCE_RECO_MIN: Record<Gravite, number> = {
  CRITIQUE: 120,
  GRAVE: 24 * 60,
  MOYEN: 3 * 24 * 60,
  FAIBLE: 7 * 24 * 60,
};

/** Outbox M2 : 10 tentatives (en secondes après la qualification). */
export const M2_PLANNING_S = [0, 30, 60, 120, 300, 600, 1800, 1800, 1800, 1800];

export const M4_LIMITES = {
  periodeMaxJours: 31,
  maxAcces: 1000,
  tailleDePage: 100,
  delaiParPageS: 3,
  nouvellesTentatives: 2,
};

export const PIECES_JOINTES = {
  tailleMaxMo: 20,
  nombreMax: 10,
  extensions: ["pdf", "png", "jpg", "jpeg", "txt", "log", "csv"],
};

export const LONGUEURS = { titre: 200, description: 4000, descriptionEvenement: 1000 };

/* ------------------------------------------------------------------ */
/* Cycle de vie (§9.7)                                                 */
/* ------------------------------------------------------------------ */

export type ActionAnalyste =
  | "assigner"
  | "qualifier"
  | "fausse-alerte"
  | "enqueter"
  | "recommander"
  | "cloturer";

type RecoMin = { statut: StatutRecommandation };

/**
 * Indique si une action est permise. Renvoie `true` ou la raison du refus,
 * qui correspond à l'erreur 422 renvoyée par l'API.
 */
export function actionPermise(
  action: ActionAnalyste,
  statut: StatutIncident,
  recos: RecoMin[],
): true | string {
  const termine = statut === "CLOS" || statut === "FAUSSE_ALERTE";
  switch (action) {
    case "assigner":
      return termine ? "Incident terminé." : true;
    case "qualifier":
      return statut === "DECLARE" ? true : "Déjà qualifié (TRANSITION_INTERDITE).";
    case "fausse-alerte":
      return statut === "DECLARE"
        ? true
        : "Seul un incident non qualifié peut être classé fausse alerte.";
    case "enqueter":
    case "recommander":
      return statut === "DECLARE"
        ? "Qualifiez d’abord l’incident."
        : termine
          ? "Incident terminé."
          : true;
    case "cloturer": {
      if (statut === "DECLARE") return "Qualifiez d’abord l’incident.";
      if (termine) return "Incident terminé.";
      const ouvertes = recos.filter((r) => r.statut === "A_FAIRE" || r.statut === "BLOQUEE");
      return ouvertes.length
        ? `${ouvertes.length} recommandation(s) non confirmée(s) (RECOMMANDATIONS_NON_CONFIRMEES).`
        : true;
    }
  }
}

/**
 * Statut automatique après une action sur les recommandations (§9.7) :
 * - une recommandation BLOQUEE ramène l'incident EN_TRAITEMENT ;
 * - toutes envoyées avec au moins une A_FAIRE : EN_ATTENTE_CONFIRMATION ;
 * - sinon le statut ne change pas (la clôture reste une décision de l'analyste).
 */
export function statutApresRecommandations(
  statut: StatutIncident,
  recos: RecoMin[],
): StatutIncident {
  if (statut === "DECLARE" || statut === "CLOS" || statut === "FAUSSE_ALERTE") return statut;
  if (recos.some((r) => r.statut === "BLOQUEE")) return "EN_TRAITEMENT";
  if (recos.some((r) => r.statut === "A_FAIRE")) return "EN_ATTENTE_CONFIRMATION";
  return statut === "QUALIFIE" ? "QUALIFIE" : statut;
}

/** §10.2 : conditions de déclenchement de M2. */
export const m2Applicable = (type: TypeIncident, gravite: Gravite, iaId?: string | null) =>
  type === "INCIDENT_IA" && (gravite === "GRAVE" || gravite === "CRITIQUE") && Boolean(iaId);

/** Identifiant d'une IA dans le registre de S1 (aiId) : un UUID. */
export const estIdentifiantS1 = (v: string) => /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(v.trim());

/* ------------------------------------------------------------------ */
/* Rôles (§5) : lus dans la claim `roles` du jeton G1                  */
/* ------------------------------------------------------------------ */

export type Espace = "RSSI" | "ANALYSTE" | "REFERENT" | "ADMIN";
export const ESPACE_LIBELLE: Record<Espace, string> = {
  RSSI: "Déclarant (RSSI)",
  ANALYSTE: "Analyste CERT",
  REFERENT: "Référent de service",
  ADMIN: "Administration",
};

/**
 * Espaces accessibles pour un compte. Le référent n'a pas de rôle G1 dédié :
 * c'est son `uid` enregistré dans S3 (POST /admin/referents) qui ouvre l'espace.
 */
export function espacesDuCompte(roles: string[], estReferent: boolean): Espace[] {
  const espaces: Espace[] = [];
  if (roles.includes("ANALYSTE_CERT")) espaces.push("ANALYSTE");
  if (roles.includes("DECLARANT_HOPITAL")) espaces.push("RSSI");
  if (estReferent) espaces.push("REFERENT");
  if (roles.includes("SUPER_ADMIN")) espaces.push("ADMIN");
  return espaces;
}

/* ------------------------------------------------------------------ */
/* Aides d'affichage                                                   */
/* ------------------------------------------------------------------ */

export function dureeLisible(ms: number) {
  const totalMin = Math.round(Math.abs(ms) / MINUTE);
  const j = Math.floor(totalMin / 1440);
  const h = Math.floor((totalMin % 1440) / 60);
  const m = totalMin % 60;
  if (j) return `${j} j ${h} h`;
  if (h) return `${h} h ${String(m).padStart(2, "0")}`;
  return `${m} min`;
}

const fmtDate = new Intl.DateTimeFormat("fr-FR", {
  day: "2-digit",
  month: "short",
  hour: "2-digit",
  minute: "2-digit",
});
const fmtHeure = new Intl.DateTimeFormat("fr-FR", {
  hour: "2-digit",
  minute: "2-digit",
  second: "2-digit",
});
export const dateCourte = (iso: string) => fmtDate.format(new Date(iso)).replace(",", " ·");
export const heure = (iso: string) => fmtHeure.format(new Date(iso));
