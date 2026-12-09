/**
 * Données de démonstration, au format exact des réponses de l'API (src/api.ts).
 * Les dates sont calculées à partir de l'heure de chargement pour que les
 * comptes à rebours (4 h / 30 min, échéances) soient réalistes.
 *
 * Les trois parcours de référence du document sont présents :
 *  A. Fausse alerte publique (INC-2026-0571) : G2 + G1, recommandations G1 et G2.
 *  B. IA défaillante (INC-2026-0590) : déclaration RSSI, M2 vers S2, décision S2.
 *  C. Compte compromis (INC-2026-0594) : ms-ia-fraude + S4, enquête M4.
 */
import type { Evenement, Incident, Recommandation, Referent, SourceAdmin } from "./api";
import { EVENEMENT_VERS_INCIDENT, MINUTE, delaiQualificationMin, type Gravite, type SourceService, type TypeEvenement, type TypeIncident } from "./domain";

export type Compte = {
  uid: string;
  nom: string;
  email: string;
  roles: string[];
  etablissements: string[];
  etablissement_actif: string | null;
  fonction: string;
};

/** Extrait du registre national des IA (S1 · ms-ai-grc), lu par S3 (§10.4) ; ia_id = aiId (UUID) de S1. */
export type IaRegistre = {
  ia_id: string;
  nom: string;
  version: string;
  classe_risque: "FAIBLE" | "MOYEN" | "ELEVE";
  certificat_id: string | null;
  proprietaire: string;
};
/** Nom lisible d'une IA du registre de démonstration (mode maquette seulement), sinon son identifiant S1. */
export const libelleIa = (iaId: string, modeReel = false) => {
  const ia = modeReel ? undefined : REGISTRE_IA.find((x) => x.ia_id === iaId);
  return ia ? `${ia.nom} v${ia.version}` : iaId;
};

export const REGISTRE_IA: IaRegistre[] = [
  { ia_id: "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f", nom: "RadioScan", version: "2.1", classe_risque: "ELEVE", certificat_id: "CERT-IA-2026-014", proprietaire: "Éditeur RadioScan" },
  { ia_id: "7a91d0c4-25be-4f3a-8e60-b1c2d3e4f5a6", nom: "DermaScan", version: "1.4", classe_risque: "MOYEN", certificat_id: "CERT-IA-2026-022", proprietaire: "Éditeur DermaScan" },
  { ia_id: "c5e8f2a1-9d34-4b6c-a7e0-112233445566", nom: "Prédiction des complications", version: "0.9", classe_risque: "ELEVE", certificat_id: null, proprietaire: "G3 · ms-ia-complications" },
  { ia_id: "e0d4b3a2-6f71-4c8d-9b25-665544332211", nom: "Medical Scribe", version: "1.0", classe_risque: "MOYEN", certificat_id: null, proprietaire: "G5 · ms-medical-scribe" },
];

/** Comptes de démonstration : claims du jeton émis par ms-identite-ins (G1). */
export const COMPTES: Compte[] = [
  {
    uid: "2210",
    nom: "Salma Benali",
    email: "salma.benali@macert-sante.ma",
    roles: ["ANALYSTE_CERT"],
    etablissements: [],
    etablissement_actif: null,
    fonction: "Analyste CERT",
  },
  {
    uid: "2215",
    nom: "Omar Chraibi",
    email: "omar.chraibi@macert-sante.ma",
    roles: ["ANALYSTE_CERT"],
    etablissements: [],
    etablissement_actif: null,
    fonction: "Analyste CERT (équipe de nuit)",
  },
  {
    uid: "1187",
    nom: "Youssef Idrissi",
    email: "y.idrissi@chu-tetouan.ma",
    roles: ["DECLARANT_HOPITAL"],
    etablissements: ["CHU_TETOUAN", "CHU_FES"],
    etablissement_actif: "CHU_TETOUAN",
    fonction: "RSSI",
  },
  {
    uid: "2047",
    nom: "Karim Alaoui",
    email: "k.alaoui@identite.sante.ma",
    roles: ["AGENT_AGENCE"],
    etablissements: [],
    etablissement_actif: null,
    fonction: "Référent G1 · ms-identite-ins",
  },
  {
    uid: "3120",
    nom: "Imane Tazi",
    email: "i.tazi@citoyen.sante.ma",
    roles: ["AGENT_AGENCE"],
    etablissements: [],
    etablissement_actif: null,
    fonction: "Référente G2 · ms-citizen-multilingual",
  },
  {
    uid: "1001",
    nom: "Nadia El Mansouri",
    email: "n.elmansouri@macert-sante.ma",
    roles: ["SUPER_ADMIN"],
    etablissements: [],
    etablissement_actif: null,
    fonction: "Administratrice S3",
  },
];

export function creerDonnees(maintenant = Date.now()) {
  const il = (min: number) => new Date(maintenant - min * MINUTE).toISOString();
  const dans = (min: number) => new Date(maintenant + min * MINUTE).toISOString();
  const m2Vide = { statut: "NON_APPLICABLE" as const, tentatives: 0 };

  const evenements: Evenement[] = [
    {
      evenement_id: "EVT-2026-11871",
      source: "ms-identite-ins",
      type: "ECHECS_CONNEXION",
      gravite_estimee: "GRAVE",
      date_detection: il(100),
      recu_le: il(100),
      compte_uid: "3305",
      etablissement_id: null,
      cible: "COMPTE",
      description: "14 échecs de connexion en 5 min sur le compte 3305 (agent.g2.fes)",
      references: [],
      incident_id: "INC-2026-0571",
      regroupe: false,
    },
    {
      evenement_id: "EVT-2026-11881",
      source: "ms-identite-ins",
      type: "CONNEXIONS_MASSIVES",
      gravite_estimee: "GRAVE",
      date_detection: il(260),
      recu_le: il(260),
      compte_uid: null,
      etablissement_id: null,
      cible: "IP:185.xx.xx.12",
      description: "220 tentatives de connexion en 30 min avec 180 CIN différentes depuis la même IP",
      references: [],
      incident_id: "INC-2026-0583",
      regroupe: false,
    },
    {
      evenement_id: "EVT-2026-11873",
      source: "ms-ia-fraude",
      type: "COMPTE_COMPROMIS",
      gravite_estimee: "GRAVE",
      date_detection: il(620),
      recu_le: il(619),
      compte_uid: "1042",
      etablissement_id: "CHU_TETOUAN",
      cible: "FSE",
      description: "140 FSE en 20 min hors horaires sur le compte 1042 (dr.x)",
      references: ["FSE-2026-00412", "FSE-2026-00413"],
      incident_id: "INC-2026-0594",
      regroupe: false,
    },
    {
      evenement_id: "EVT-2026-11874",
      source: "ms-mdp-clinique",
      type: "ACCES_ANORMAL",
      gravite_estimee: "GRAVE",
      date_detection: il(600),
      recu_le: il(600),
      compte_uid: "1042",
      etablissement_id: "CHU_TETOUAN",
      cible: "COMPTE",
      description: "200 dossiers ouverts entre 3 h 00 et 3 h 40 par le compte 1042",
      references: [],
      incident_id: "INC-2026-0594",
      regroupe: true,
    },
  ];

  const incidents: Incident[] = [
    {
      numero: "INC-2026-0601",
      type: "RANCONGICIEL",
      titre: "Postes de l’accueil chiffrés, demande de rançon affichée",
      description: "12 postes de l’accueil des urgences affichent une demande de rançon. Réseau isolé à 09:05.",
      gravite: "CRITIQUE",
      gravite_estimee: "CRITIQUE",
      statut: "DECLARE",
      etablissement_id: "HOPITAL_HASSAN2_AGADIR",
      origine: "DECLARATION",
      declarant: "Rachid Amrani · RSSI",
      date_detection: il(25),
      date_declaration: il(12),
      echeance_qualification: dans(18),
      perimetre: "Accueil des urgences",
      evenements: [],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(12), auteur: "Rachid Amrani · RSSI", libelle: "Déclaration reçue" },
        { date: il(12), auteur: "S3", libelle: "Délai de qualification démarré (critique : 30 min)", automatique: true },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [
        { id: "PJ-0601-1", nom: "capture-rancon.png", taille_ko: 412, ajoutee_par: "Rachid Amrani", ajoutee_le: il(11), sha256: "9f2c…a41e" },
      ],
    },
    {
      numero: "INC-2026-0571",
      type: "FAUSSE_ALERTE_PUBLIQUE",
      titre: "« Épidémie de choléra à Fès : n’allez plus aux urgences »",
      description: "Signalée par le RSSI du CHU de Fès : alerte publique diffusée sans validation humaine ; compte émetteur 3305 visé par des échecs de connexion.",
      gravite: "CRITIQUE",
      gravite_estimee: "CRITIQUE",
      statut: "EN_ATTENTE_CONFIRMATION",
      etablissement_id: "CHU_FES",
      origine: "DECLARATION",
      declarant: "Youssef Idrissi · RSSI",
      date_detection: il(190),
      date_declaration: il(189),
      echeance_qualification: il(159),
      date_qualification: il(176),
      analyste: "Salma Benali",
      compte_uid: "3305",
      cible: "ALERTE_PUBLIQUE:ALR-2026-118",
      perimetre: "Région Fès-Meknès, 12 000 citoyens",
      justification: "Alerte fausse diffusée massivement ; compte émetteur probablement compromis.",
      evenements: ["EVT-2026-11871"],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(189), auteur: "Youssef Idrissi · RSSI", libelle: "Déclaration reçue" },
        { date: il(189), auteur: "S3", libelle: "Incident créé (critique : qualification sous 30 min)", automatique: true },
        { date: il(178), auteur: "Salma Benali", libelle: "Incident assigné" },
        { date: il(176), auteur: "Salma Benali", libelle: "Qualifié « Critique »" },
        { date: il(170), auteur: "Salma Benali", libelle: "Recommandation adressée à G2 · ms-citizen-multilingual" },
        { date: il(169), auteur: "Salma Benali", libelle: "Recommandation adressée à G1 · ms-identite-ins" },
        { date: il(150), auteur: "Imane Tazi", libelle: "Recommandation confirmée : alerte retirée et démenti publié" },
        { date: il(100), auteur: "Salma Benali", libelle: "Alerte rattachée par l’analyste : échecs de connexion (même compte 3305)" },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
    },
    {
      numero: "INC-2026-0583",
      type: "HAMECONNAGE",
      titre: "Campagne de SMS « mise à jour de votre carte AMO »",
      description: "Connexions massives depuis la même IP ; faux site collectant les CIN et codes OTP.",
      gravite: "GRAVE",
      gravite_estimee: "GRAVE",
      statut: "QUALIFIE",
      etablissement_id: null,
      origine: "ALERTE",
      date_detection: il(260),
      date_declaration: il(260),
      echeance_qualification: il(20),
      date_qualification: il(227),
      analyste: "Salma Benali",
      cible: "IP:185.xx.xx.12",
      evenements: ["EVT-2026-11881"],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(260), auteur: "ms-identite-ins", libelle: "Alerte reçue : connexions massives", automatique: true },
        { date: il(227), auteur: "Salma Benali", libelle: "Qualifié « Grave » en 33 min" },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
    },
    {
      numero: "INC-2026-0590",
      type: "INCIDENT_IA",
      titre: "RadioScan v2.1 n’a pas détecté 3 tumeurs confirmées",
      description: "3 tumeurs confirmées par biopsie non signalées par RadioScan v2.1 entre le 2 et le 4 du mois.",
      gravite: "GRAVE",
      gravite_estimee: "GRAVE",
      statut: "EN_ATTENTE_CONFIRMATION",
      etablissement_id: "CHU_TETOUAN",
      origine: "DECLARATION",
      declarant: "Youssef Idrissi · RSSI",
      date_detection: il(330),
      date_declaration: il(300),
      echeance_qualification: il(60),
      date_qualification: il(254),
      analyste: "Salma Benali",
      ia_id: "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f",
      certificat_id: "CERT-IA-2026-014",
      perimetre: "CHU de Tétouan, radiologie",
      justification: "Erreurs de détection confirmées, risque pour les patients.",
      evenements: [],
      notification_m2: {
        statut: "ACQUITTE",
        tentatives: 1,
        reference_s2: "DOS-CERT-2026-077",
        derniere_tentative: il(254),
        classe_risque: "ELEVE",
      },
      decisions_s2: [
        { reference_s2: "DOS-CERT-2026-077", decision: "EN_EXAMEN", date_decision: il(200), commentaire: "Dossier transmis au comité de certification." },
      ],
      historique: [
        { date: il(300), auteur: "Youssef Idrissi · RSSI", libelle: "Déclaration reçue" },
        { date: il(300), auteur: "S3", libelle: "Délai de qualification démarré (4 h)", automatique: true },
        { date: il(254), auteur: "Salma Benali", libelle: "Qualifié « Grave » · IA RadioScan" },
        { date: il(254), auteur: "S3", libelle: "Classe de risque lue dans S1 : ÉLEVÉ", automatique: true },
        { date: il(254), auteur: "S3", libelle: "Notification M2 envoyée à S2 · accusé DOS-CERT-2026-077", automatique: true },
        { date: il(200), auteur: "ms-certification-dm-ia", libelle: "Décision S2 : en examen par le comité", automatique: true },
        { date: il(190), auteur: "Salma Benali", libelle: "Recommandation adressée au CHU de Tétouan" },
      ],
      messages: [
        { auteur: "Salma Benali", role: "ANALYSTE_CERT", contenu: "Merci de confirmer que la version 2.1 a bien été isolée.", date: il(189) },
      ],
      audits: [],
      pieces_jointes: [
        { id: "PJ-0590-1", nom: "journaux-radio.log", taille_ko: 238, ajoutee_par: "Youssef Idrissi", ajoutee_le: il(299), sha256: "4b1d…07cc" },
      ],
    },
    {
      numero: "INC-2026-0594",
      type: "COMPTE_COMPROMIS",
      titre: "Compte 1042 (dr.x) : activité nocturne anormale",
      description: "Rafale de FSE hors horaires puis 200 dossiers ouverts entre 3 h et 3 h 40.",
      gravite: "GRAVE",
      gravite_estimee: "GRAVE",
      statut: "EN_TRAITEMENT",
      etablissement_id: "CHU_TETOUAN",
      origine: "ALERTE",
      date_detection: il(620),
      date_declaration: il(619),
      echeance_qualification: il(379),
      date_qualification: il(573),
      analyste: "Salma Benali",
      compte_uid: "1042",
      cible: "FSE",
      justification: "Deux sources concordantes sur le même compte.",
      evenements: ["EVT-2026-11873", "EVT-2026-11874"],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(619), auteur: "ms-ia-fraude", libelle: "Alerte reçue : compte compromis", automatique: true },
        { date: il(600), auteur: "ms-mdp-clinique", libelle: "Alerte regroupée : accès anormal (même compte 1042)", automatique: true },
        { date: il(573), auteur: "Salma Benali", libelle: "Qualifié « Grave » en 46 min" },
        { date: il(560), auteur: "Salma Benali", libelle: "Recommandation adressée à G1 · ms-identite-ins" },
        { date: il(90), auteur: "Karim Alaoui", libelle: "Blocage signalé : le titulaire est en congé, réinitialisation impossible sans lui" },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
    },
    {
      numero: "INC-2026-0596",
      type: "COMPTE_COMPROMIS",
      titre: "Compte 5120 de la pharmacie utilisé depuis deux postes",
      description: "Même compte de la pharmacie hospitalière utilisé depuis deux sites à 12 min d’intervalle.",
      gravite: "MOYEN",
      gravite_estimee: "MOYEN",
      statut: "DECLARE",
      etablissement_id: "CHU_TETOUAN",
      origine: "DECLARATION",
      declarant: "Youssef Idrissi · RSSI",
      date_detection: il(52),
      date_declaration: il(51),
      echeance_qualification: dans(189),
      compte_uid: "5120",
      cible: "COMPTE",
      evenements: [],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(51), auteur: "Youssef Idrissi · RSSI", libelle: "Déclaration reçue" },
        { date: il(51), auteur: "S3", libelle: "Incident créé (qualification sous 4 h)", automatique: true },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
    },
    {
      numero: "INC-2026-0560",
      type: "CYBERATTAQUE",
      titre: "Échanges de documents refusés en série",
      description: "Échanges refusés en série avec un laboratoire ; partenaire de test mal configuré, aucune tentative malveillante.",
      gravite: "FAIBLE",
      gravite_estimee: "FAIBLE",
      statut: "FAUSSE_ALERTE",
      etablissement_id: "CHU_IBN_SINA_RABAT",
      origine: "DECLARATION",
      declarant: "RSSI du CHU Ibn Sina",
      date_detection: il(1500),
      date_declaration: il(1500),
      echeance_qualification: il(1260),
      analyste: "Salma Benali",
      justification: "Certificat de test d’un laboratoire partenaire, configuration corrigée par G5.",
      evenements: [],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(1500), auteur: "RSSI du CHU Ibn Sina", libelle: "Déclaration reçue" },
        { date: il(1482), auteur: "Salma Benali", libelle: "Classé fausse alerte en 18 min" },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
    },
    {
      numero: "INC-2026-0548",
      type: "FUITE_DONNEES",
      titre: "Export massif hors projet autorisé (schéma region_fes)",
      description: "100 000 lignes exportées en 10 min par le compte chercheur 4410.",
      gravite: "GRAVE",
      gravite_estimee: "GRAVE",
      statut: "CLOS",
      etablissement_id: "CHU_FES",
      origine: "DECLARATION",
      declarant: "Youssef Idrissi · RSSI",
      date_detection: il(9 * 1440),
      date_declaration: il(9 * 1440),
      echeance_qualification: il(9 * 1440 - 240),
      date_qualification: il(9 * 1440 - 95),
      analyste: "Salma Benali",
      compte_uid: "4410",
      cible: "SCHEMA:region_fes",
      evenements: [],
      notification_m2: m2Vide,
      decisions_s2: [],
      historique: [
        { date: il(9 * 1440), auteur: "Youssef Idrissi · RSSI", libelle: "Déclaration reçue" },
        { date: il(9 * 1440 - 95), auteur: "Salma Benali", libelle: "Qualifié « Grave »" },
        { date: il(8 * 1440), auteur: "Salma Benali", libelle: "Incident clôturé · avis CNDP transmis" },
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
      cloture: {
        cause_racine: "Compte chercheur sans projet actif, droits non révoqués",
        mesures: "Accès bloqué par G3, export supprimé",
        lecons: "Révoquer automatiquement les droits à la fin d’un projet",
        notification_cndp: true,
        signalement_macert_national: false,
      },
    },
  ];

  const recommandations: Recommandation[] = [
    {
      id: "REC-2026-0142",
      incident_numero: "INC-2026-0571",
      gravite: "CRITIQUE",
      destinataire_type: "GROUPE",
      groupe: "G1",
      service: "ms-identite-ins",
      action: "Suspendre le compte 3305 (agent.g2.fes) et révoquer ses jetons",
      contexte: "Activité d’authentification anormale sur le compte qui a diffusé une fausse alerte publique.",
      echeance: il(49),
      statut: "A_FAIRE",
      cree_le: il(169),
      cree_par: "Salma Benali",
    },
    {
      id: "REC-2026-0141",
      incident_numero: "INC-2026-0571",
      gravite: "CRITIQUE",
      destinataire_type: "GROUPE",
      groupe: "G2",
      service: "ms-citizen-multilingual",
      action: "Retirer l’alerte ALR-2026-118 et publier un démenti dans toutes les langues",
      contexte: "Fausse alerte diffusée à 12 000 citoyens de la région Fès-Meknès.",
      echeance: il(50),
      statut: "CONFIRMEE",
      cree_le: il(170),
      cree_par: "Salma Benali",
      commentaire: "Alerte retirée à 21:15, démenti publié en arabe, français, amazighe et anglais.",
      confirme_par: "Imane Tazi",
      confirme_le: il(150),
    },
    {
      id: "REC-2026-0150",
      incident_numero: "INC-2026-0590",
      gravite: "GRAVE",
      destinataire_type: "ETABLISSEMENT",
      etablissement_id: "CHU_TETOUAN",
      action: "Cesser d’utiliser RadioScan v2.1 jusqu’à la décision du comité de certification",
      contexte: "IA de classe de risque élevé ; erreurs de détection confirmées.",
      echeance: dans(1250),
      statut: "A_FAIRE",
      cree_le: il(190),
      cree_par: "Salma Benali",
    },
    {
      id: "REC-2026-0133",
      incident_numero: "INC-2026-0594",
      gravite: "GRAVE",
      destinataire_type: "GROUPE",
      groupe: "G1",
      service: "ms-identite-ins",
      action: "Réinitialiser les facteurs d’authentification du compte 1042 et imposer un nouvel OTP",
      contexte: "Compte utilisé la nuit pour des FSE et des ouvertures massives de dossiers.",
      echeance: dans(880),
      statut: "BLOQUEE",
      cree_le: il(560),
      cree_par: "Salma Benali",
      commentaire: "Le titulaire est en congé, réinitialisation impossible sans lui.",
      confirme_par: "Karim Alaoui",
      confirme_le: il(90),
    },
    {
      id: "REC-2026-0120",
      incident_numero: "INC-2026-0548",
      gravite: "GRAVE",
      destinataire_type: "GROUPE",
      groupe: "G3",
      service: "ms-entrepot-omop",
      action: "Bloquer l’accès du compte chercheur 4410 et supprimer l’export",
      contexte: "Export massif hors projet autorisé.",
      echeance: il(8 * 1440 + 60),
      statut: "CONFIRMEE",
      cree_le: il(9 * 1440 - 90),
      cree_par: "Salma Benali",
      commentaire: "Accès bloqué, export supprimé.",
      confirme_par: "Référent G3",
      confirme_le: il(8 * 1440 + 120),
    },
  ];

  const referents: Referent[] = [
    { uid: "2047", nom: "Karim Alaoui", groupe: "G1", service: "ms-identite-ins", suppleant: false },
    { uid: "2051", nom: "Hajar Bennani", groupe: "G1", service: "ms-identite-ins", suppleant: true },
    { uid: "2060", nom: "Omar Fassi", groupe: "G1", service: "ms-ia-fraude", suppleant: false },
    { uid: "3120", nom: "Imane Tazi", groupe: "G2", service: "ms-citizen-multilingual", suppleant: false },
    { uid: "3144", nom: "Mehdi Lahlou", groupe: "G2", service: "ms-pharmacy-sentinel", suppleant: false },
    { uid: "4102", nom: "Référent G3", groupe: "G3", service: "ms-entrepot-omop", suppleant: false },
    { uid: "5203", nom: "Sara Ouazzani", groupe: "G5", service: "ms-health-data-exchange", suppleant: false },
  ];

  const sources: SourceAdmin[] = [
    { service: "ms-identite-ins", groupe: "G1", active: true, derniere_alerte: il(100) },
    { service: "ms-ia-fraude", groupe: "G1", active: true, derniere_alerte: il(619) },
    // G2, G3 et G5 n'envoient pas d'alertes automatiques (V5) : sources désactivées.
    { service: "ms-citizen-multilingual", groupe: "G2", active: false, derniere_alerte: null },
    { service: "ms-pharmacy-sentinel", groupe: "G2", active: false, derniere_alerte: null },
    { service: "entrepot-omop", groupe: "G3", active: false, derniere_alerte: null },
    { service: "ms-health-data-exchange", groupe: "G5", active: false, derniere_alerte: null },
    { service: "ms-mdp-clinique", groupe: "G4", active: true, derniere_alerte: il(600) },
  ];

  const h = historique(maintenant);
  return {
    incidents: [...incidents, ...h.incidents],
    evenements: [...evenements, ...h.evenements],
    recommandations: [...recommandations, ...h.recommandations],
    referents,
    sources,
  };
}

/** Analystes à qui un incident peut être assigné (comptes ayant le rôle ANALYSTE_CERT). */
export const ANALYSTES = () => COMPTES.filter((c) => c.roles.includes("ANALYSTE_CERT"));

/**
 * Historique des 3 derniers mois : 24 incidents terminés (INC-2026-0500 à 0523).
 * Ils donnent du volume aux indicateurs (loi 05-20) et aux listes paginées
 * (format { content, page, size, total } du §8.3).
 */
function historique(maintenant: number) {
  const il = (min: number) => new Date(maintenant - min * MINUTE).toISOString();
  type Modele = {
    type: TypeIncident;
    titre: string;
    gravite: Gravite;
    etab: string | null;
    source?: SourceService;
    evt?: TypeEvenement;
    cible?: string;
    reco?: { groupe?: "G1" | "G2" | "G3" | "G5"; service?: string; action: string };
    fausse?: boolean;
    cndp?: boolean;
  };
  const modeles: Modele[] = [
    { type: "HAMECONNAGE", titre: "SMS « remboursement AMO » vers des assurés", gravite: "MOYEN", etab: "CHU_CASA", cible: "URL:amo-rembourse.xyz", reco: { groupe: "G2", service: "ms-citizen-multilingual", action: "Prévenir les citoyens de la campagne d’hameçonnage" } },
    { type: "COMPTE_COMPROMIS", titre: "Échecs de connexion répétés sur un compte infirmier", gravite: "MOYEN", etab: "CHU_FES", source: "ms-identite-ins", evt: "ECHECS_CONNEXION", cible: "COMPTE", reco: { groupe: "G1", service: "ms-identite-ins", action: "Imposer un nouveau code OTP au titulaire" } },
    { type: "RANCONGICIEL", titre: "Postes du service des urgences chiffrés", gravite: "CRITIQUE", etab: "HOPITAL_HASSAN2_AGADIR", reco: { action: "Isoler les postes touchés et restaurer depuis les sauvegardes hors ligne" }, cndp: true },
    { type: "FUITE_DONNEES", titre: "Accès hors établissement à des dossiers", gravite: "GRAVE", etab: "CHU_IBN_SINA_RABAT", source: "ms-mdp-clinique", evt: "ACCES_HORS_ETABLISSEMENT", cible: "COMPTE", reco: { action: "Retirer les droits du compte sur les dossiers des autres établissements" }, cndp: true },
    { type: "INDISPONIBILITE", titre: "Serveur de prise de rendez-vous hors service", gravite: "FAIBLE", etab: "CHU_TETOUAN", reco: { action: "Rétablir le service et vérifier les sauvegardes" } },
    { type: "CYBERATTAQUE", titre: "Échanges suspects sur la passerelle d’échange", gravite: "GRAVE", etab: "CHU_RABAT", reco: { groupe: "G5", service: "ms-health-data-exchange", action: "Révoquer le partenaire ou le certificat inconnu" } },
    { type: "COMPTE_COMPROMIS", titre: "Ordonnances en série depuis un compte de pharmacie", gravite: "MOYEN", etab: "CHU_RABAT", cible: "COMPTE", fausse: true },
    { type: "FAUSSE_ALERTE_PUBLIQUE", titre: "Message erroné sur une pénurie de vaccins", gravite: "GRAVE", etab: "CHU_FES", cible: "ALERTE_PUBLIQUE:ALR-2026-090", reco: { groupe: "G2", service: "ms-citizen-multilingual", action: "Retirer l’alerte publique et publier un démenti" } },
  ];
  const incidents: Incident[] = [];
  const evenements: Evenement[] = [];
  const recommandations: Recommandation[] = [];
  const analystes = ["Salma Benali", "Omar Chraibi"];
  for (let k = 0; k < 24; k++) {
    const m = modeles[k % modeles.length];
    const numero = `INC-2026-${String(500 + k).padStart(4, "0")}`;
    const debut = Math.round((88 - k * 3.4) * 1440); // réparti sur 3 mois, du plus ancien au plus récent
    const delai = delaiQualificationMin(m.gravite);
    const horsDelai = k % 9 === 4; // 2 qualifications sur 24 hors délai
    const qualifie = horsDelai ? delai + 50 : Math.round(delai * (0.2 + (k % 5) * 0.12));
    const analyste = analystes[k % 2];
    const etab = m.etab;
    const compte = m.cible === "COMPTE" ? String(5100 + k) : null;
    const evtId = m.source ? `EVT-2026-${11200 + k * 7}` : undefined;
    if (m.source && m.evt && evtId)
      evenements.push({
        evenement_id: evtId,
        source: m.source,
        type: m.evt,
        gravite_estimee: m.gravite,
        date_detection: il(debut + 3),
        recu_le: il(debut),
        compte_uid: compte,
        etablissement_id: etab,
        cible: m.cible ?? "COMPTE",
        description: m.titre,
        references: [],
        incident_id: numero,
        regroupe: false,
      });
    incidents.push({
      numero,
      type: m.evt ? EVENEMENT_VERS_INCIDENT[m.evt] : m.type,
      titre: m.titre,
      description: m.titre,
      gravite: m.gravite,
      gravite_estimee: m.gravite,
      statut: m.fausse ? "FAUSSE_ALERTE" : "CLOS",
      etablissement_id: etab,
      origine: m.source ? "ALERTE" : "DECLARATION",
      declarant: m.source ? undefined : "RSSI de l’établissement",
      date_detection: il(debut + 20),
      date_declaration: il(debut),
      echeance_qualification: il(debut - delai),
      date_qualification: m.fausse ? undefined : il(debut - qualifie),
      analyste,
      compte_uid: compte ?? undefined,
      cible: m.cible,
      justification: m.fausse ? "Pic d’activité légitime : campagne de vaccination" : undefined,
      evenements: evtId ? [evtId] : [],
      notification_m2: { statut: "NON_APPLICABLE", tentatives: 0 },
      decisions_s2: [],
      historique: [
        { date: il(debut), auteur: m.source ?? "RSSI de l’établissement", libelle: m.source ? "Alerte reçue" : "Déclaration reçue", automatique: Boolean(m.source) },
        m.fausse
          ? { date: il(debut - 40), auteur: analyste, libelle: "Classé fausse alerte : pic d’activité légitime" }
          : { date: il(debut - qualifie), auteur: analyste, libelle: `Qualifié${horsDelai ? " (hors délai)" : ""}` },
        ...(m.fausse ? [] : [{ date: il(debut - 2 * 1440), auteur: analyste, libelle: `Incident clôturé${m.cndp ? " · avis CNDP transmis" : ""}` }]),
      ],
      messages: [],
      audits: [],
      pieces_jointes: [],
      cloture: m.fausse
        ? undefined
        : {
            cause_racine: "Voir le retour d’expérience archivé",
            mesures: m.reco?.action ?? "Mesures appliquées par l’établissement",
            lecons: "Partagées avec les référents",
            notification_cndp: Boolean(m.cndp),
            signalement_macert_national: m.gravite === "CRITIQUE",
          },
    });
    if (m.reco && !m.fausse)
      recommandations.push({
        id: `REC-2026-${String(60 + k).padStart(4, "0")}`,
        incident_numero: numero,
        gravite: m.gravite,
        destinataire_type: m.reco.groupe ? "GROUPE" : "ETABLISSEMENT",
        groupe: m.reco.groupe,
        service: m.reco.service,
        etablissement_id: m.reco.groupe ? undefined : (etab ?? undefined),
        action: m.reco.action,
        contexte: m.titre,
        echeance: il(debut - 1440),
        statut: "CONFIRMEE",
        cree_le: il(debut - qualifie - 10),
        cree_par: analyste,
        commentaire: "Mesure appliquée.",
        confirme_par: m.reco.groupe ? `Référent ${m.reco.groupe}` : "RSSI de l’établissement",
        confirme_le: il(debut - 1.5 * 1440),
      });
  }
  return { incidents, evenements, recommandations };
}

/** Résultat simulé de l'enquête M4 (S4 renvoie des AuditEvent FHIR, convertis par S3). */
export function accesM4Simules(debutIso: string) {
  // 200 ouvertures entre 3 h 00 et 3 h 40 (heure locale), la première nuit de la période.
  const nuit = new Date(debutIso);
  nuit.setHours(3, 0, 0, 0);
  if (nuit.getTime() < new Date(debutIso).getTime()) nuit.setDate(nuit.getDate() + 1);
  const base = nuit.getTime();
  return Array.from({ length: 200 }, (_, i) => ({
    date: new Date(base + i * 12_000).toISOString(),
    action: (i % 17 === 0 ? "U" : "R") as "R" | "U",
    dossier_ref: `Patient/••••${(0xa91f + i * 37).toString(16).toUpperCase().slice(-4)}`,
    etablissement_id: i % 23 === 11 ? "CHU_FES" : "CHU_TETOUAN",
    ip: "185.xx.xx.12",
  }));
}
