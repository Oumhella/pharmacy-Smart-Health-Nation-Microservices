/**
 * Contrat d'API de S3 côté front : types d'échange (snake_case, identiques au JSON)
 * et catalogue des endpoints (§9.1 du document v2.4).
 *
 * La maquette n'appelle pas le réseau : chaque écran indique l'endpoint qu'il utilisera
 * (voir la page « Contrat API » et les notes pour les développeurs). Le front définitif
 * remplacera les données de src/data.ts par des appels `fetch` vers ces routes.
 */
import type {
  DecisionS2,
  DestinataireType,
  Gravite,
  Groupe,
  SourceService,
  StatutIncident,
  StatutM2,
  StatutRecommandation,
  TypeEvenement,
  TypeIncident,
} from "./domain";

export const PREFIXE = "/api/v1/macert";

/* ------------------------------------------------------------------ */
/* Types d'échange                                                     */
/* ------------------------------------------------------------------ */

export type EntreeHistorique = {
  date: string;
  auteur: string;
  libelle: string;
  automatique?: boolean;
  /** Entrée réservée au CERT (enquête M4, alertes) : filtrée par le serveur pour le RSSI. */
  interne?: boolean;
};

export type Message = { auteur: string; role: "ANALYSTE_CERT" | "DECLARANT_HOPITAL"; contenu: string; date: string };

export type AccesM4 = {
  date: string;
  action: "C" | "R" | "U" | "D" | "E";
  dossier_ref: string;
  etablissement_id: string;
  ip: string;
};

export type Audit = {
  audit_id: string;
  compte_uid: string;
  debut: string;
  fin: string;
  motif: string;
  lance_par: string;
  lance_le: string;
  nb_resultats: number;
  acces: AccesM4[];
};

export type NotificationM2 = {
  statut: StatutM2;
  tentatives: number;
  reference_s2?: string;
  derniere_tentative?: string;
  classe_risque?: "FAIBLE" | "MOYEN" | "ELEVE" | null;
};

export type DecisionS2Recue = {
  reference_s2: string;
  decision: DecisionS2;
  date_decision: string;
  commentaire: string;
};

export type PieceJointe = {
  id: string;
  nom: string;
  taille_ko: number;
  ajoutee_par: string;
  ajoutee_le: string;
  sha256: string;
};

export type Cloture = {
  cause_racine: string;
  mesures: string;
  lecons: string;
  notification_cndp: boolean;
  signalement_macert_national: boolean;
};

/** GET /incidents/{numero} */
export type Incident = {
  numero: string;
  type: TypeIncident;
  titre: string;
  description: string;
  gravite: Gravite;
  gravite_estimee: Gravite;
  statut: StatutIncident;
  etablissement_id: string | null;
  origine: "DECLARATION" | "ALERTE";
  declarant?: string;
  date_detection: string;
  date_declaration: string;
  echeance_qualification: string;
  date_qualification?: string;
  analyste?: string;
  ia_id?: string;
  certificat_id?: string;
  perimetre?: string;
  compte_uid?: string;
  cible?: string;
  justification?: string;
  evenements: string[];
  notification_m2: NotificationM2;
  decisions_s2: DecisionS2Recue[];
  historique: EntreeHistorique[];
  messages: Message[];
  audits: Audit[];
  pieces_jointes: PieceJointe[];
  cloture?: Cloture;
};

/** POST /evenements (porte commune) + champs ajoutés par S3 */
export type Evenement = {
  evenement_id: string;
  source: SourceService;
  type: TypeEvenement;
  gravite_estimee: Gravite;
  date_detection: string;
  recu_le: string;
  compte_uid: string | null;
  etablissement_id: string | null;
  cible: string;
  description: string;
  references: string[];
  incident_id: string;
  regroupe: boolean;
};

/** GET /recommandations/{id} */
export type Recommandation = {
  id: string;
  incident_numero: string;
  gravite: Gravite;
  destinataire_type: DestinataireType;
  groupe?: Groupe;
  service?: string;
  etablissement_id?: string;
  action: string;
  contexte: string;
  echeance: string;
  statut: StatutRecommandation;
  cree_le: string;
  cree_par: string;
  commentaire?: string;
  confirme_par?: string;
  confirme_le?: string;
};

/** GET /admin/referents */
export type Referent = {
  uid: string;
  nom: string;
  groupe: Groupe;
  service: string;
  suppleant: boolean;
};

/** GET /admin/sources */
export type SourceAdmin = {
  service: SourceService;
  groupe: Groupe;
  active: boolean;
  derniere_alerte: string | null;
};

/** Format d'erreur commun G1 (§15). */
export type ErreurApi = {
  status: number;
  error: string;
  code: string;
  message: string;
  path: string;
  timestamp: string;
};

/** Réponse paginée commune (§8.3). */
export type Page<T> = { content: T[]; page: number; size: number; total: number };

/** Taille de page utilisée par les écrans (le serveur accepte ?page=&size=, 20 par défaut). */
export const TAILLE_PAGE = 10;

/* ------------------------------------------------------------------ */
/* Erreurs (§8.4, §15) et leur traitement à l'écran                    */
/* ------------------------------------------------------------------ */

/** Codes HTTP d'erreur affichés avec un titre et un conseil (§8.4, §15). */
export type CodeErreurHttp = "401" | "403" | "404" | "409" | "422" | "429" | "503" | "500";

export type ErreurAffichee = ErreurApi & {
  correlation_id: string;
  titre: string;
  conseil: string;
  /** Le client peut-il renvoyer la même requête (même Idempotency-Key) ? */
  rejouable: boolean;
};

export const ERREURS: Record<CodeErreurHttp, Omit<ErreurAffichee, "path" | "timestamp" | "correlation_id">> = {
  "401": { status: 401, error: "Unauthorized", code: "UNAUTHENTICATED", message: "Jeton expiré.", titre: "Votre session a expiré", conseil: "Reconnectez-vous avec Smart Health ID : vous reviendrez sur cette page.", rejouable: true },
  "403": { status: 403, error: "Forbidden", code: "FORBIDDEN", message: "Rôle insuffisant pour cette ressource.", titre: "Accès refusé", conseil: "Votre rôle ne permet pas cette action. La tentative est tracée.", rejouable: false },
  "404": { status: 404, error: "Not Found", code: "INCIDENT_INCONNU", message: "Incident inexistant ou d’un autre établissement.", titre: "Incident introuvable", conseil: "Ce numéro n’existe pas, ou il appartient à un autre établissement que le vôtre.", rejouable: false },
  "409": { status: 409, error: "Conflict", code: "CONFLIT_VERSION", message: "Incident modifié entre-temps.", titre: "L’incident a été modifié entre-temps", conseil: "Un autre analyste a agi sur cet incident pendant votre saisie. Relisez-le, puis refaites votre action : votre saisie est conservée.", rejouable: false },
  "422": { status: 422, error: "Unprocessable Entity", code: "TRANSITION_INTERDITE", message: "Action impossible dans le statut actuel.", titre: "Action impossible dans le statut actuel", conseil: "Le statut de l’incident ne permet pas cette action (machine d’états §9.7). Relisez l’incident.", rejouable: false },
  "429": { status: 429, error: "Too Many Requests", code: "TROP_DE_REQUETES", message: "Limite de débit atteinte.", titre: "Trop de requêtes", conseil: "Patientez 30 secondes (en-tête Retry-After) puis réessayez : votre saisie est conservée.", rejouable: true },
  "503": { status: 503, error: "Service Unavailable", code: "SERVICE_INDISPONIBLE", message: "S3 indisponible.", titre: "maCERT-Santé est momentanément indisponible", conseil: "La gateway a répondu à la place de S3. Réessayez dans quelques instants : votre saisie est conservée. En cas d’urgence vitale, appelez la permanence du maCERT.", rejouable: true },
  "500": { status: 500, error: "Internal Server Error", code: "ERREUR_INTERNE", message: "Erreur non prévue.", titre: "Erreur inattendue", conseil: "Réessayez plus tard. Si l’erreur persiste, transmettez la référence ci-dessous à l’équipe G4.", rejouable: true },
};

