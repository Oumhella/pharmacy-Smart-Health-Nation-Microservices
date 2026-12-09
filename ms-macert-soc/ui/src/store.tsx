/**
 * État de l'application et actions (une par endpoint de S3). Deux implémentations, même interface :
 *
 *  - maquette (défaut) : données simulées (src/data.ts) et mêmes règles que le serveur : machine
 *    d'états (§9.7), M2 (§10.2), M4 (§9.4), regroupement des alertes (§11.5), recommandations (§12) ;
 *  - réel (VITE_MODE_API=reel, src/storeReel.tsx) : appels fetch vers S3 avec le jeton G1.
 *
 * Les actions renvoient une promesse : true (ou le numéro créé) si l'appel a réussi, false sinon
 * (l'erreur est alors affichée par-dessus le formulaire, dont la saisie est conservée).
 */
import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from "react";
import type { Audit, Cloture, ErreurAffichee, Evenement, Incident, PieceJointe, Recommandation, Referent } from "./api";
import { PREFIXE } from "./api";
import { MODE_REEL } from "./client/config";
import { ANALYSTES, COMPTES, REGISTRE_IA, accesM4Simules, creerDonnees, type Compte } from "./data";
import { ACCUEIL, COMMUNES, PAGES } from "./navigation";
import { useStoreReel } from "./storeReel";
import {
  ECHEANCE_RECO_MIN,
  EVENEMENT_VERS_INCIDENT,
  FENETRE_REGROUPEMENT_MIN,
  GRAVITE_LIBELLE,
  M2_PLANNING_S,
  MINUTE,
  STATUT_RECO_LIBELLE,
  delaiQualificationMin,
  espacesDuCompte,
  m2Applicable,
  statutApresRecommandations,
  type DecisionS2,
  type DestinataireType,
  type Espace,
  type Gravite,
  type Groupe,
  type SourceService,
  type StatutRecommandation,
  type TypeEvenement,
  type TypeIncident,
} from "./domain";

export type Modale =
  | { type: "qualifier" }
  | { type: "fausse-alerte" }
  | { type: "recommander" }
  | { type: "cloturer" }
  | { type: "modifier-reco" | "annuler-reco"; recoId: string }
  | { type: "evenement"; evenementId: string }
  | { type: "rattacher" }
  | { type: "simuler-alerte" }
  | { type: "assigner"; numeros: string[] }
  | null;

/** Page à ouvrir juste après une connexion (démo guidée, liens). */
export type Cible = { page: string; numero?: string; onglet?: string; recoId?: string };

/** Fichier choisi par l'utilisateur ; `fichier` est envoyé en multipart en mode réel. */
export type FichierJoint = { nom: string; taille_ko: number; fichier?: File };

export type DeclarationInput = {
  type: TypeIncident;
  titre: string;
  description: string;
  date_detection: string;
  gravite_estimee: Gravite;
  ia_id?: string;
  perimetre: string;
  fichiers: FichierJoint[];
};

/** Analyste assignable (GET /analystes, comptes ANALYSTE_CERT actifs chez G1). */
export type AnalysteAssignable = { uid: string; nom: string };

export type QualificationInput = {
  type: TypeIncident;
  gravite: Gravite;
  ia_id?: string;
  certificat_id?: string;
  perimetre?: string;
  justification: string;
};

export type RecommandationInput = {
  destinataire_type: DestinataireType;
  groupe?: Groupe;
  service?: string;
  etablissement_id?: string;
  action: string;
  echeance: string;
};

export type AuditInput = { compte_uid: string; debut: string; fin: string; motif: string };

export type AlerteInput = {
  source: SourceService;
  type: TypeEvenement;
  gravite_estimee: Gravite;
  compte_uid: string | null;
  etablissement_id: string | null;
  cible: string;
  description: string;
};

type Donnees = ReturnType<typeof creerDonnees>;

const iso = (t = Date.now()) => new Date(t).toISOString();
const prochainNumero = (incidents: Incident[]) =>
  `INC-2026-${String(Math.max(...incidents.map((i) => Number(i.numero.slice(-4)))) + 1).padStart(4, "0")}`;

/**
 * §11.5 : une alerte rejoint un incident non terminé si une alerte de cet incident,
 * reçue dans les 2 dernières heures, concerne le même compte_uid ou la même cible
 * identifiée (forme NATURE:identifiant ; « COMPTE » ou « FSE » seuls ne suffisent pas).
 */
export function incidentPourRegroupement(
  alerte: { compte_uid: string | null; cible: string },
  incidents: Incident[],
  evenements: Evenement[],
  maintenant = Date.now(),
) {
  return incidents.find(
    (inc) =>
      inc.statut !== "CLOS" &&
      inc.statut !== "FAUSSE_ALERTE" &&
      evenements.some(
        (e) =>
          e.incident_id === inc.numero &&
          maintenant - new Date(e.recu_le).getTime() <= FENETRE_REGROUPEMENT_MIN * MINUTE &&
          ((alerte.compte_uid && e.compte_uid === alerte.compte_uid) ||
            (alerte.cible.includes(":") && e.cible === alerte.cible)),
      ),
  );
}

function useStoreMaquette() {
  const [donnees, setDonnees] = useState<Donnees>(() => creerDonnees());
  const [compte, setCompte] = useState<Compte | null>(null);
  const [espace, setEspace] = useState<Espace>("ANALYSTE");
  const [page, setPage] = useState("connexion");
  const [numero, setNumero] = useState("INC-2026-0571");
  const [recoId, setRecoId] = useState("REC-2026-0142");
  const [onglet, setOnglet] = useState("Chronologie");
  const [modale, setModale] = useState<Modale>(null);
  const [toastState, setToastState] = useState<{ message: string; ton: "success" | "error" } | null>(null);
  const [s2Indisponible, setS2Indisponible] = useState(false);
  const s2Ref = useRef(false);
  s2Ref.current = s2Indisponible;
  const timers = useRef<number[]>([]);
  /** Erreur d'une action (POST, PATCH, DELETE) : fenêtre par-dessus le formulaire, saisie conservée. */
  const [erreurApi, setErreurApi] = useState<ErreurAffichee | null>(null);
  /** Erreur ou chargement d'une page (GET). */
  const [erreurPage, setErreurPage] = useState<ErreurAffichee | null>(null);
  const [chargement, setChargement] = useState(false);
  const [sessionExpiree, setSessionExpiree] = useState(false);

  const toast = useCallback((message: string, ton: "success" | "error" = "success") => {
    setToastState({ message, ton });
    window.setTimeout(() => setToastState(null), 3200);
  }, []);

  const auteur = compte?.nom ?? "Système";
  const referentDe = (c: Compte | null) => donnees.referents.find((r) => r.uid === c?.uid);
  const referent = referentDe(compte);
  const espaces = compte ? espacesDuCompte(compte.roles, Boolean(referent)) : [];

  /** Toute page hors du périmètre de l'espace mène à la page 403 (et serait tracée). */
  const aller = (cible: string) => {
    const autorisee = PAGES[espace].includes(cible) || COMMUNES.includes(cible);
    setPage(autorisee ? cible : "refuse");
    setErreurPage(null);
  };

  /** Bouton « Réessayer » d'une page en erreur. */
  const recharger = () => {
    setErreurPage(null);
    setChargement(true);
    timers.current.push(window.setTimeout(() => setChargement(false), 600));
  };

  const changerEspace = (e: Espace) => {
    setEspace(e);
    setPage(ACCUEIL[e]);
    setErreurPage(null);
  };

  const connecter = (c: Compte | null, etablissement?: string, cible?: Cible) => {
    setModale(null);
    if (!c) {
      setCompte(null);
      setPage("connexion");
      return;
    }
    const cc = etablissement ? { ...c, etablissement_actif: etablissement } : c;
    setSessionExpiree(false);
    setErreurPage(null);
    setErreurApi(null);
    setCompte(cc);
    const esp = espacesDuCompte(cc.roles, Boolean(referentDe(cc)));
    if (!esp.length) {
      setPage("refuse");
      return;
    }
    const e = cible ? (esp.find((x) => PAGES[x].includes(cible.page)) ?? esp[0]) : esp[0];
    setEspace(e);
    if (cible?.numero) setNumero(cible.numero);
    if (cible?.onglet) setOnglet(cible.onglet);
    if (cible?.recoId) setRecoId(cible.recoId);
    setPage(cible && (PAGES[e].includes(cible.page) || COMMUNES.includes(cible.page)) ? cible.page : ACCUEIL[e]);
  };

  const ouvrirIncident = (n: string, ong = "Chronologie") => {
    setNumero(n);
    setOnglet(ong);
    setPage(espace === "RSSI" ? "incident-rssi" : PAGES[espace].includes("incident") ? "incident" : "refuse");
    setErreurPage(null);
  };
  const ouvrirReco = (id: string) => {
    setRecoId(id);
    setPage("reco-detail");
    setErreurPage(null);
  };

  /* ---------------- mutations internes ---------------- */

  const majIncident = (n: string, f: (i: Incident) => Incident) =>
    setDonnees((d) => ({ ...d, incidents: d.incidents.map((i) => (i.numero === n ? f(i) : i)) }));

  const histo = (libelle: string, opts: { auteur?: string; automatique?: boolean; interne?: boolean; date?: string } = {}) => ({
    date: opts.date ?? iso(),
    auteur: opts.auteur ?? auteur,
    libelle,
    automatique: opts.automatique,
    interne: opts.interne,
  });

  /** Recalcule le statut après une action sur les recommandations (§9.7). */
  const recalculerStatut = (d: Donnees, n: string): Donnees => {
    const recos = d.recommandations.filter((r) => r.incident_numero === n);
    return {
      ...d,
      incidents: d.incidents.map((i) => {
        if (i.numero !== n) return i;
        const nouveau = statutApresRecommandations(i.statut, recos);
        return nouveau === i.statut
          ? i
          : { ...i, statut: nouveau, historique: [...i.historique, histo(`Statut automatique : ${nouveau}`, { auteur: "S3", automatique: true })] };
      }),
    };
  };

  /* ---------------- actions (une par endpoint) ---------------- */

  /** POST /incidents */
  const declarer = async (input: DeclarationInput): Promise<string | undefined> => {
    const n = prochainNumero(donnees.incidents);
    const maintenant = Date.now();
    const ia = REGISTRE_IA.find((x) => x.ia_id === input.ia_id);
    const incident: Incident = {
      numero: n,
      type: input.type,
      titre: input.titre,
      description: input.description,
      gravite: input.gravite_estimee,
      gravite_estimee: input.gravite_estimee,
      statut: "DECLARE",
      etablissement_id: compte?.etablissement_actif ?? null,
      origine: "DECLARATION",
      declarant: `${auteur} · RSSI`,
      date_detection: input.date_detection,
      date_declaration: iso(maintenant),
      echeance_qualification: iso(maintenant + delaiQualificationMin(input.gravite_estimee) * MINUTE),
      ia_id: input.ia_id,
      certificat_id: ia?.certificat_id ?? undefined,
      perimetre: input.perimetre,
      evenements: [],
      notification_m2: { statut: "NON_APPLICABLE", tentatives: 0 },
      decisions_s2: [],
      historique: [
        histo("Déclaration reçue", { auteur: `${auteur} · RSSI` }),
        histo(
          `Délai de qualification démarré (${input.gravite_estimee === "CRITIQUE" ? "critique : 30 min" : "4 h"})`,
          { auteur: "S3", automatique: true },
        ),
      ],
      messages: [],
      audits: [],
      pieces_jointes: input.fichiers.map((f, k) => ({
        id: `PJ-${n.slice(-4)}-${k + 1}`,
        nom: f.nom,
        taille_ko: f.taille_ko,
        ajoutee_par: auteur,
        ajoutee_le: iso(maintenant),
        sha256: "calculé par le serveur",
      })),
    };
    setDonnees((d) => ({ ...d, incidents: [incident, ...d.incidents] }));
    setNumero(n);
    return n;
  };

  /** POST /incidents/{numero}/assignation · corps { "analyste_uid": "2215" } (absent = soi-même) */
  const assigner = async (numeros: string[], analysteUid = compte?.uid) => {
    const a = ANALYSTES().find((x) => x.uid === analysteUid);
    const nom = a?.nom ?? auteur;
    numeros.forEach((n) =>
      majIncident(n, (i) => ({
        ...i,
        analyste: nom,
        historique: [...i.historique, histo(nom === auteur ? "Incident pris en charge" : `Incident assigné à ${nom} (uid ${analysteUid})`)],
      })),
    );
    toast(numeros.length > 1 ? `${numeros.length} incidents assignés à ${nom}.` : `${numeros[0]} assigné à ${nom}.`);
    return true;
  };

  /** Simulation de l'outbox M2 (en accéléré : 1 s de démo = 1 tentative). */
  const lancerM2 = (n: string) => {
    let tentative = 0;
    const etape = () => {
      tentative += 1;
      if (s2Ref.current) {
        const fin = tentative >= M2_PLANNING_S.length;
        majIncident(n, (i) => ({
          ...i,
          notification_m2: { ...i.notification_m2, statut: fin ? "ECHEC" : "EN_ATTENTE", tentatives: tentative, derniere_tentative: iso() },
          historique: fin
            ? [...i.historique, histo("M2 en ÉCHEC après 10 tentatives : relance manuelle possible", { auteur: "S3", automatique: true, interne: true })]
            : i.historique,
        }));
        if (fin) toast(`M2 en échec pour ${n} : S2 injoignable.`, "error");
        else timers.current.push(window.setTimeout(etape, 900));
        return;
      }
      majIncident(n, (i) => ({ ...i, notification_m2: { ...i.notification_m2, statut: "ENVOYE", tentatives: tentative, derniere_tentative: iso() } }));
      timers.current.push(
        window.setTimeout(() => {
          const ref = `DOS-CERT-2026-${String(80 + Math.floor(Math.random() * 19)).padStart(3, "0")}`;
          majIncident(n, (i) => ({
            ...i,
            notification_m2: { ...i.notification_m2, statut: "ACQUITTE", reference_s2: ref },
            historique: [...i.historique, histo(`Notification M2 acquittée par S2 · ${ref}`, { auteur: "S3", automatique: true })],
          }));
          toast(`M2 : accusé de réception ${ref} reçu de S2.`);
        }, 1200),
      );
    };
    timers.current.push(window.setTimeout(etape, 600));
  };

  /** POST /incidents/{numero}/qualification (+ lecture S1 et M2 si applicable) */
  const qualifier = async (n: string, q: QualificationInput) => {
    const ia = REGISTRE_IA.find((x) => x.ia_id === q.ia_id);
    const m2 = m2Applicable(q.type, q.gravite, q.ia_id) && Boolean(ia?.certificat_id);
    majIncident(n, (i) => {
      const entrees = [histo(`Qualifié « ${GRAVITE_LIBELLE[q.gravite]} » : ${q.justification}`)];
      if (q.ia_id)
        entrees.push(
          histo(ia ? `Classe de risque lue dans S1 : ${ia.classe_risque}` : "S1 n’a pas répondu en 2 s : classe_risque = null", {
            auteur: "S3",
            automatique: true,
          }),
        );
      if (m2) entrees.push(histo("Notification M2 mise en file (outbox) vers S2", { auteur: "S3", automatique: true }));
      else if (q.type === "INCIDENT_IA")
        entrees.push(histo("M2 non applicable (gravité < GRAVE ou IA non certifiée par S2)", { auteur: "S3", automatique: true }));
      return {
        ...i,
        ...q,
        certificat_id: ia?.certificat_id ?? q.certificat_id,
        statut: "QUALIFIE",
        date_qualification: iso(),
        analyste: i.analyste ?? auteur,
        notification_m2: m2
          ? { statut: "EN_ATTENTE", tentatives: 0, classe_risque: ia?.classe_risque ?? null }
          : { statut: "NON_APPLICABLE", tentatives: 0 },
        historique: [...i.historique, ...entrees],
      };
    });
    if (m2) lancerM2(n);
    toast(m2 ? "Incident qualifié : notification M2 en cours d’envoi." : "Incident qualifié.");
    return true;
  };

  /** POST /incidents/{numero}/notifications-m2/renvoi */
  const renvoyerM2 = async (n: string) => {
    majIncident(n, (i) => ({
      ...i,
      notification_m2: { ...i.notification_m2, statut: "EN_ATTENTE", tentatives: 0 },
      historique: [...i.historique, histo("Relance manuelle de la notification M2")],
    }));
    lancerM2(n);
  };

  /** POST /incidents/{numero}/decisions-s2 (appelé par S2 ; simulé ici) */
  const recevoirDecisionS2 = (n: string, decision: DecisionS2) => {
    majIncident(n, (i) => ({
      ...i,
      decisions_s2: [
        ...i.decisions_s2,
        {
          reference_s2: i.notification_m2.reference_s2 ?? "",
          decision,
          date_decision: iso(),
          commentaire:
            decision === "SUSPENDU"
              ? "Suspension jusqu’à une nouvelle évaluation sur jeu de test scellé."
              : decision === "RETIRE"
                ? "Certificat retiré définitivement."
                : decision === "MAINTENU"
                  ? "Erreurs non reproduites sur le jeu de test scellé."
                  : "Dossier transmis au comité.",
        },
      ],
      historique: [...i.historique, histo(`Décision S2 reçue : ${decision}`, { auteur: "ms-certification-dm-ia", automatique: true })],
    }));
    toast(`Décision de S2 reçue : ${decision}.`);
  };

  /** POST /incidents/{numero}/fausse-alerte */
  const fausseAlerte = async (n: string, justification: string) => {
    majIncident(n, (i) => ({
      ...i,
      statut: "FAUSSE_ALERTE",
      justification,
      analyste: i.analyste ?? auteur,
      historique: [...i.historique, histo(`Classé fausse alerte : ${justification}`)],
    }));
    toast("Incident classé comme fausse alerte.");
    return true;
  };

  /** POST /incidents/{numero}/recommandations */
  const ajouterReco = async (n: string, r: RecommandationInput) => {
    setDonnees((d) => {
      const inc = d.incidents.find((i) => i.numero === n)!;
      const reco: Recommandation = {
        id: `REC-2026-${String(143 + d.recommandations.length).padStart(4, "0")}`,
        incident_numero: n,
        gravite: inc.gravite,
        ...r,
        contexte: inc.titre,
        statut: "A_FAIRE",
        cree_le: iso(),
        cree_par: auteur,
      };
      const dest = r.destinataire_type === "GROUPE" ? `${r.groupe} · ${r.service}` : r.etablissement_id;
      const d2 = {
        ...d,
        recommandations: [...d.recommandations, reco],
        incidents: d.incidents.map((i) =>
          i.numero === n
            ? {
                ...i,
                statut: i.statut === "QUALIFIE" ? ("EN_TRAITEMENT" as const) : i.statut === "EN_ATTENTE_CONFIRMATION" ? ("EN_TRAITEMENT" as const) : i.statut,
                historique: [...i.historique, histo(`Recommandation adressée à ${dest}`)],
              }
            : i,
        ),
      };
      return recalculerStatut(d2, n);
    });
    toast("Recommandation envoyée au destinataire.");
    return true;
  };

  /** PATCH /recommandations/{id} (échéance, action, ou statut ANNULEE) */
  const modifierReco = async (id: string, patch: Partial<Pick<Recommandation, "action" | "echeance">> & { annuler?: string }) => {
    setDonnees((d) => {
      const reco = d.recommandations.find((r) => r.id === id)!;
      const d2 = {
        ...d,
        recommandations: d.recommandations.map((r) =>
          r.id === id
            ? { ...r, ...(patch.action ? { action: patch.action } : {}), ...(patch.echeance ? { echeance: patch.echeance } : {}), ...(patch.annuler ? { statut: "ANNULEE" as const, commentaire: patch.annuler } : {}) }
            : r,
        ),
        incidents: d.incidents.map((i) =>
          i.numero === reco.incident_numero
            ? { ...i, historique: [...i.historique, histo(patch.annuler ? `Recommandation ${id} annulée : ${patch.annuler}` : `Recommandation ${id} modifiée`)] }
            : i,
        ),
      };
      return recalculerStatut(d2, reco.incident_numero);
    });
    toast(patch.annuler ? "Recommandation annulée." : "Recommandation modifiée.");
    return true;
  };

  /** POST /recommandations/{id}/confirmation */
  const confirmerReco = async (id: string, statut: Extract<StatutRecommandation, "CONFIRMEE" | "BLOQUEE">, commentaire: string) => {
    setDonnees((d) => {
      const reco = d.recommandations.find((r) => r.id === id)!;
      const d2 = {
        ...d,
        recommandations: d.recommandations.map((r) =>
          r.id === id ? { ...r, statut, commentaire, confirme_par: auteur, confirme_le: iso() } : r,
        ),
        incidents: d.incidents.map((i) =>
          i.numero === reco.incident_numero
            ? { ...i, historique: [...i.historique, histo(`Recommandation ${STATUT_RECO_LIBELLE[statut].toLowerCase()} : ${commentaire}`)] }
            : i,
        ),
      };
      return recalculerStatut(d2, reco.incident_numero);
    });
    toast(statut === "CONFIRMEE" ? "Correction confirmée : l’analyste est informé." : "Blocage signalé à l’analyste.");
    return true;
  };

  /** POST /incidents/{numero}/cloture */
  const cloturer = async (n: string, c: Cloture) => {
    majIncident(n, (i) => ({
      ...i,
      statut: "CLOS",
      cloture: c,
      historique: [
        ...i.historique,
        histo(
          `Incident clôturé${c.notification_cndp ? " · avis CNDP transmis" : ""}${c.signalement_macert_national ? " · signalé au maCERT national" : ""}`,
        ),
      ],
    }));
    toast("Incident clôturé.");
    return true;
  };

  /** POST /incidents/{numero}/messages */
  const envoyerMessage = async (n: string, texte: string) => {
    majIncident(n, (i) => ({
      ...i,
      messages: [...i.messages, { auteur, role: espace === "RSSI" ? "DECLARANT_HOPITAL" : "ANALYSTE_CERT", contenu: texte, date: iso() }],
    }));
    return true;
  };

  /** POST /incidents/{numero}/pieces-jointes */
  const ajouterPJ = async (n: string, fichiers: FichierJoint[]) => {
    majIncident(n, (i) => ({
      ...i,
      pieces_jointes: [
        ...i.pieces_jointes,
        ...fichiers.map<PieceJointe>((f, k) => ({
          id: `PJ-${n.slice(-4)}-${i.pieces_jointes.length + k + 1}`,
          nom: f.nom,
          taille_ko: f.taille_ko,
          ajoutee_par: auteur,
          ajoutee_le: iso(),
          sha256: "calculé par le serveur",
        })),
      ],
      historique: [...i.historique, histo(`${fichiers.length} pièce(s) jointe(s) ajoutée(s)`)],
    }));
    toast("Pièce jointe ajoutée.");
    return true;
  };

  /** POST /incidents/{numero}/audits (M4 vers S4) */
  const lancerAudit = (n: string, a: AuditInput, scenario: "ok" | "vide" | "panne"): Promise<Audit | "504" | null> =>
    new Promise<Audit | "504">((resolve) => {
      window.setTimeout(() => {
        if (scenario === "panne") {
          majIncident(n, (i) => ({
            ...i,
            historique: [...i.historique, histo("Enquête M4 échouée : S4 n’a pas répondu (504 AUDIT_INDISPONIBLE)", { auteur: "S3", automatique: true, interne: true })],
          }));
          resolve("504");
          return;
        }
        const acces = scenario === "vide" ? [] : accesM4Simules(a.debut);
        const audit: Audit = {
          audit_id: `AUD-2026-${String(31 + Math.floor(Math.random() * 60)).padStart(4, "0")}`,
          ...a,
          lance_par: auteur,
          lance_le: iso(),
          nb_resultats: acces.length,
          acces,
        };
        majIncident(n, (i) => ({
          ...i,
          statut: i.statut === "QUALIFIE" ? "EN_TRAITEMENT" : i.statut,
          audits: [audit, ...i.audits],
          historique: [
            ...i.historique,
            histo(`Enquête M4 ${audit.audit_id} sur le compte ${a.compte_uid} : ${acces.length} accès`, { interne: true }),
            ...(i.statut === "QUALIFIE" ? [histo("Statut automatique : EN_TRAITEMENT (première action)", { auteur: "S3", automatique: true })] : []),
          ],
        }));
        resolve(audit);
      }, 1600);
    });

  /** POST /evenements (porte commune ; appelé par les services sources, simulé ici) */
  const recevoirAlerte = (a: AlerteInput) => {
    const maintenant = Date.now();
    const existant = incidentPourRegroupement(a, donnees.incidents, donnees.evenements, maintenant);
    const evtId = `EVT-2026-${11900 + donnees.evenements.length}`;
    const n = existant?.numero ?? prochainNumero(donnees.incidents);
    const evt: Evenement = { ...a, evenement_id: evtId, date_detection: iso(maintenant - 2 * MINUTE), recu_le: iso(maintenant), references: [], incident_id: n, regroupe: Boolean(existant) };
    setDonnees((d) => {
      const evenements = [evt, ...d.evenements];
      if (existant)
        return {
          ...d,
          evenements,
          incidents: d.incidents.map((i) =>
            i.numero === n
              ? { ...i, evenements: [...i.evenements, evtId], historique: [...i.historique, histo(`Alerte regroupée : ${a.type} (${a.source})`, { auteur: a.source, automatique: true })] }
              : i,
          ),
        };
      const incident: Incident = {
        numero: n,
        type: EVENEMENT_VERS_INCIDENT[a.type],
        titre: a.description.slice(0, 120),
        description: a.description,
        gravite: a.gravite_estimee,
        gravite_estimee: a.gravite_estimee,
        statut: "DECLARE",
        etablissement_id: a.etablissement_id,
        origine: "ALERTE",
        date_detection: evt.date_detection,
        date_declaration: evt.recu_le,
        echeance_qualification: iso(maintenant + delaiQualificationMin(a.gravite_estimee) * MINUTE),
        compte_uid: a.compte_uid ?? undefined,
        cible: a.cible,
        evenements: [evtId],
        notification_m2: { statut: "NON_APPLICABLE", tentatives: 0 },
        decisions_s2: [],
        historique: [
          histo(`Alerte reçue : ${a.type}`, { auteur: a.source, automatique: true }),
          histo("Incident créé automatiquement", { auteur: "S3", automatique: true }),
        ],
        messages: [],
        audits: [],
        pieces_jointes: [],
      };
      return { ...d, evenements, incidents: [incident, ...d.incidents] };
    });
    return { evenement_id: evtId, incident_id: n, regroupe: Boolean(existant) };
  };

  /** DELETE /incidents/{numero}/evenements/{id} : l'alerte détachée ouvre un nouvel incident. */
  const detacher = async (n: string, evtId: string) => {
    const evt = donnees.evenements.find((e) => e.evenement_id === evtId)!;
    const nouveau = prochainNumero(donnees.incidents);
    setDonnees((d) => ({
      ...d,
      evenements: d.evenements.map((e) => (e.evenement_id === evtId ? { ...e, incident_id: nouveau, regroupe: false } : e)),
      incidents: [
        {
          numero: nouveau,
          type: EVENEMENT_VERS_INCIDENT[evt.type],
          titre: evt.description.slice(0, 120),
          description: evt.description,
          gravite: evt.gravite_estimee,
          gravite_estimee: evt.gravite_estimee,
          statut: "DECLARE",
          etablissement_id: evt.etablissement_id,
          origine: "ALERTE",
          date_detection: evt.date_detection,
          date_declaration: iso(),
          echeance_qualification: iso(Date.now() + delaiQualificationMin(evt.gravite_estimee) * MINUTE),
          compte_uid: evt.compte_uid ?? undefined,
          cible: evt.cible,
          evenements: [evtId],
          notification_m2: { statut: "NON_APPLICABLE", tentatives: 0 },
          decisions_s2: [],
          historique: [histo(`Créé par détachement de ${evtId} depuis ${n}`)],
          messages: [],
          audits: [],
          pieces_jointes: [],
        },
        ...d.incidents.map((i) =>
          i.numero === n
            ? { ...i, evenements: i.evenements.filter((e) => e !== evtId), historique: [...i.historique, histo(`Alerte ${evtId} détachée vers ${nouveau}`, { interne: true })] }
            : i,
        ),
      ],
    }));
    toast(`Alerte détachée : nouvel incident ${nouveau} à qualifier.`);
  };

  /** POST /incidents/{numero}/evenements/{id} */
  const rattacher = async (n: string, evtId: string) => {
    const evt = donnees.evenements.find((e) => e.evenement_id === evtId)!;
    setDonnees((d) => ({
      ...d,
      evenements: d.evenements.map((e) => (e.evenement_id === evtId ? { ...e, incident_id: n, regroupe: true } : e)),
      incidents: d.incidents.map((i) =>
        i.numero === n
          ? { ...i, evenements: [...i.evenements, evtId], historique: [...i.historique, histo(`Alerte ${evtId} rattachée manuellement (venant de ${evt.incident_id})`, { interne: true })] }
          : i.numero === evt.incident_id
            ? { ...i, evenements: i.evenements.filter((e) => e !== evtId), historique: [...i.historique, histo(`Alerte ${evtId} déplacée vers ${n}`, { interne: true })] }
            : i,
      ),
    }));
    toast(`Alerte ${evtId} rattachée à ${n}.`);
    return true;
  };

  /** POST / DELETE /admin/referents */
  const ajouterReferent = async (r: Referent) => {
    setDonnees((d) => ({ ...d, referents: [...d.referents.filter((x) => x.uid !== r.uid), r] }));
    toast(`Référent ${r.nom} enregistré pour ${r.service}.`);
    return true;
  };
  const supprimerReferent = async (uid: string) => {
    setDonnees((d) => ({ ...d, referents: d.referents.filter((x) => x.uid !== uid) }));
    toast("Référent retiré.");
  };

  /** PUT /admin/sources/{service} */
  const basculerSource = async (service: SourceService) => {
    setDonnees((d) => ({ ...d, sources: d.sources.map((s) => (s.service === service ? { ...s, active: !s.active } : s)) }));
  };

  const reinitialiser = () => {
    timers.current.forEach((t) => window.clearTimeout(t));
    timers.current = [];
    setDonnees(creerDonnees());
    setS2Indisponible(false);
    setErreurApi(null);
    setErreurPage(null);
    setChargement(false);
    toast("Données de démonstration réinitialisées.");
  };

  useEffect(() => () => timers.current.forEach((t) => window.clearTimeout(t)), []);

  /** GET /pieces-jointes/{id} (le navigateur enregistre le fichier en mode réel). */
  const telechargerPJ = async (p: PieceJointe) => {
    toast(`Téléchargement de ${p.nom} (GET /pieces-jointes/${p.id}).`);
  };

  /** GET /indicateurs/rapport.pdf?du=&au= */
  const exporterRapport = async () => {
    toast(`Rapport PDF généré (GET ${PREFIXE}/indicateurs/rapport.pdf?du=…&au=…).`);
  };

  const analystes: AnalysteAssignable[] = ANALYSTES().map((a) => ({ uid: a.uid, nom: a.nom }));

  return {
    ...donnees,
    /** false : maquette (données simulées, outils de démonstration visibles). */
    modeReel: false as boolean,
    /** Mode réel : message d'échec de la connexion G1 (retour refusé, state invalide). */
    erreurConnexion: null as string | null,
    /** Mode réel : redirection vers la page de connexion G1 (PKCE). */
    seConnecterG1: () => {},
    /**
     * Mode réel : établissements du RSSI quand son jeton n'a pas d'établissement actif (plusieurs
     * affectations) ; G1 n'a pas d'écran de choix, c'est S3 qui le propose. null sinon.
     */
    etablissementsAChoisir: null as string[] | null,
    /** Mode réel : nouveau jeton demandé à G1 avec etablissement_id (claim etablissement_actif). */
    choisirEtablissement: (_id: string) => {},
    /** Mode réel : relit les listes de l'espace courant (le SOC le fait toutes les 10 s). */
    actualiser: async () => {},
    analystes,
    telechargerPJ,
    exporterRapport,
    compte,
    referent,
    espaces,
    espace,
    changerEspace,
    connecter,
    page,
    aller,
    numero,
    ouvrirIncident,
    recoId,
    ouvrirReco,
    onglet,
    setOnglet,
    modale,
    setModale,
    toastState,
    toast,
    s2Indisponible,
    setS2Indisponible,
    erreurApi,
    setErreurApi,
    erreurPage,
    chargement,
    recharger,
    sessionExpiree,
    declarer,
    assigner,
    qualifier,
    renvoyerM2,
    recevoirDecisionS2,
    fausseAlerte,
    ajouterReco,
    modifierReco,
    confirmerReco,
    cloturer,
    envoyerMessage,
    ajouterPJ,
    lancerAudit,
    recevoirAlerte,
    detacher,
    rattacher,
    ajouterReferent,
    supprimerReferent,
    basculerSource,
    reinitialiser,
    echeanceParDefaut: (g: Gravite) => iso(Date.now() + ECHEANCE_RECO_MIN[g] * MINUTE),
  };
}

export type Store = ReturnType<typeof useStoreMaquette>;
const StoreContext = createContext<Store | null>(null);

function ProviderMaquette({ children }: { children: ReactNode }) {
  return <StoreContext.Provider value={useStoreMaquette()}>{children}</StoreContext.Provider>;
}

function ProviderReel({ children }: { children: ReactNode }) {
  return <StoreContext.Provider value={useStoreReel()}>{children}</StoreContext.Provider>;
}

/**
 * Mode choisi à la construction (VITE_MODE_API=reel) ; les tests peuvent le forcer. Deux composants
 * distincts : l'ordre des hooks d'une instance ne change jamais.
 */
export function StoreProvider({ children, modeReel = MODE_REEL }: { children: ReactNode; modeReel?: boolean }) {
  return modeReel ? <ProviderReel>{children}</ProviderReel> : <ProviderMaquette>{children}</ProviderMaquette>;
}

export function useStore() {
  const s = useContext(StoreContext);
  if (!s) throw new Error("StoreProvider manquant");
  return s;
}

/** Incident sélectionné (page de détail). */
export function useIncident() {
  const s = useStore();
  return s.incidents.find((i) => i.numero === s.numero) ?? s.incidents[0];
}

export { COMPTES };
