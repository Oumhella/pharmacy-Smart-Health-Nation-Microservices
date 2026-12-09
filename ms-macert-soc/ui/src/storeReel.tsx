/**
 * Front définitif (T29, T30) : même interface que la maquette (src/store.tsx), mais l'état vient de S3.
 *
 *  - connexion G1 en code d'autorisation + PKCE (src/client/auth.ts), jeton Bearer sur chaque appel ;
 *  - Idempotency-Key sur chaque POST, X-Correlation-ID, erreurs du §15 affichées sans perdre la saisie ;
 *  - listes de l'espace relues toutes les 10 s (tableau de bord SOC, file, alertes) ;
 *  - aucune donnée n'est inventée : les outils de démonstration (alerte simulée, décision S2, réponse
 *    simulée de l'API) sont masqués dans ce mode.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { Audit, Cloture, ErreurAffichee, Incident, PieceJointe, Recommandation, Referent } from "./api";
import { decoderClaims, deconnecter, demarrerConnexion, lireSession, traiterRetour } from "./client/auth";
import { CONFIG } from "./client/config";
import {
  depuisDetail,
  depuisEvenement,
  depuisRecommandation,
  depuisReferent,
  depuisSource,
  fusionnerIncidents,
  remplacerPar,
  type EvenementApi,
  type IncidentDetailApi,
  type IncidentResumeApi,
  type Nommer,
  type ReferentApi,
  type SourceApi,
} from "./client/conversion";
import { ErreurHttp, appeler, lireTout, quandSessionExpiree, telecharger } from "./client/http";
import type { Compte, creerDonnees } from "./data";
import {
  ECHEANCE_RECO_MIN,
  ESPACE_LIBELLE,
  MINUTE,
  espacesDuCompte,
  type DecisionS2,
  type Espace,
  type Gravite,
  type Groupe,
  type SourceService,
  type StatutRecommandation,
} from "./domain";
import { ACCUEIL, PAGES, pageAutorisee } from "./navigation";
import type {
  AlerteInput,
  AnalysteAssignable,
  AuditInput,
  Cible,
  DeclarationInput,
  FichierJoint,
  Modale,
  QualificationInput,
  RecommandationInput,
  Store,
} from "./store";

type Donnees = ReturnType<typeof creerDonnees>;
type Moi = {
  sub: string;
  uid: string | null;
  roles: string[];
  etablissements: string[];
  etablissement_actif: string | null;
  services_referent: { groupe: Groupe; service: string }[];
};

const VIDE: Donnees = { incidents: [], evenements: [], recommandations: [], referents: [], sources: [] };
const iso = (t = Date.now()) => new Date(t).toISOString();

const FONCTION: [string, string][] = [
  ["ANALYSTE_CERT", "Analyste CERT"],
  ["DECLARANT_HOPITAL", "RSSI d’établissement"],
  ["SUPER_ADMIN", "Administration de la plateforme"],
];

export function useStoreReel(): Store {
  const [donnees, setDonnees] = useState<Donnees>(VIDE);
  const [compte, setCompte] = useState<Compte | null>(null);
  const [moi, setMoi] = useState<Moi | null>(null);
  const [analystes, setAnalystes] = useState<AnalysteAssignable[]>([]);
  const [espace, setEspace] = useState<Espace>("ANALYSTE");
  const [page, setPage] = useState("connexion");
  const [numero, setNumero] = useState("");
  const [recoId, setRecoId] = useState("");
  const [onglet, setOnglet] = useState("Chronologie");
  const [modale, setModale] = useState<Modale>(null);
  const [toastState, setToastState] = useState<{ message: string; ton: "success" | "error" } | null>(null);
  const [erreurApi, setErreurApi] = useState<ErreurAffichee | null>(null);
  const [erreurPage, setErreurPage] = useState<ErreurAffichee | null>(null);
  const [chargement, setChargement] = useState(false);
  const [sessionExpiree, setSessionExpiree] = useState(false);
  const [erreurConnexion, setErreurConnexion] = useState<string | null>(null);
  const [etablissementsAChoisir, setEtablissementsAChoisir] = useState<string[] | null>(null);

  /* Valeurs lues par les rappels asynchrones (minuteur, réponses) sans recréer ces rappels */
  const etat = useRef({ espace, page, numero, compte, analystes });
  etat.current = { espace, page, numero, compte, analystes };

  const toast = useCallback((message: string, ton: "success" | "error" = "success") => {
    setToastState({ message, ton });
    window.setTimeout(() => setToastState(null), 3200);
  }, []);

  /** uid → nom affiché (analystes lus chez G1, compte connecté). */
  const nommer: Nommer = useCallback((uid) => {
    if (!uid) return undefined;
    const { analystes: a, compte: c } = etat.current;
    return a.find((x) => x.uid === uid)?.nom ?? (c?.uid === uid ? c.nom : undefined);
  }, []);

  const referent: Referent | undefined = moi?.services_referent.length
    ? { uid: moi.uid ?? "", nom: compte?.nom ?? "", groupe: moi.services_referent[0].groupe, service: moi.services_referent[0].service, suppleant: false }
    : undefined;
  const espaces = moi ? espacesDuCompte(moi.roles, Boolean(moi.services_referent.length)) : [];

  /* ------------------------------------------------------------------ session */

  const terminerSession = useCallback((expiree: boolean) => {
    setSessionExpiree(expiree);
    setModale(null);
    setErreurApi(null);
    setErreurPage(null);
    setCompte(null);
    setMoi(null);
    setEtablissementsAChoisir(null);
    setDonnees(VIDE);
    setPage("connexion");
  }, []);

  useEffect(() => quandSessionExpiree(() => terminerSession(true)), [terminerSession]);

  /** Erreur d'une action : fenêtre par-dessus le formulaire (401 : retour à la connexion). */
  const executer = useCallback(async <T,>(action: () => Promise<T>): Promise<T | undefined> => {
    try {
      return await action();
    } catch (e) {
      if (e instanceof ErreurHttp) {
        if (e.erreur.status !== 401) setErreurApi(e.erreur);
      } else toast("Erreur inattendue du navigateur.", "error");
      return undefined;
    }
  }, [toast]);

  /* ------------------------------------------------------------------ lectures */

  const chargerListes = useCallback(async (e: Espace) => {
    const lire = async <T,>(chemin: string, max?: number) => lireTout<T>(chemin, max);
    if (e === "ANALYSTE" || e === "RSSI") {
      const [incidents, recos, evenements] = await Promise.all([
        lire<IncidentResumeApi>("/incidents"),
        lire<Parameters<typeof depuisRecommandation>[0]>("/recommandations"),
        e === "ANALYSTE" ? lire<EvenementApi>("/evenements", 300) : Promise.resolve([] as EvenementApi[]),
      ]);
      setDonnees((d) => ({
        ...d,
        incidents: fusionnerIncidents(incidents, d.incidents, nommer, etat.current.numero),
        recommandations: recos.map((r) => depuisRecommandation(r, nommer)),
        evenements: evenements.map(depuisEvenement),
      }));
    } else if (e === "REFERENT") {
      const recos = await lire<Parameters<typeof depuisRecommandation>[0]>("/recommandations");
      setDonnees((d) => ({ ...d, recommandations: recos.map((r) => depuisRecommandation(r, nommer)) }));
    } else {
      const [referents, sources, m2] = await Promise.all([
        appeler<ReferentApi[]>("GET", "/admin/referents"),
        appeler<SourceApi[]>("GET", "/admin/sources"),
        lire<IncidentResumeApi>("/incidents?m2=true"),
      ]);
      setDonnees((d) => ({
        ...d,
        referents: referents.map((r) => depuisReferent(r, nommer)),
        sources: sources.map(depuisSource) as unknown as Donnees["sources"],
        incidents: fusionnerIncidents(m2, d.incidents, nommer, etat.current.numero),
      }));
    }
  }, [nommer]);

  /** GET /incidents/{numero} : le détail complète l'incident de la liste. */
  const chargerDetail = useCallback(async (n: string) => {
    const brut = await appeler<IncidentDetailApi>("GET", `/incidents/${encodeURIComponent(n)}`);
    const { incident, recommandations } = depuisDetail(brut, nommer);
    setDonnees((d) => ({
      ...d,
      incidents: remplacerPar(d.incidents, [incident], (i) => i.numero),
      recommandations: remplacerPar(d.recommandations.filter((r) => r.incident_numero !== n), recommandations, (r) => r.id),
    }));
    return incident;
  }, [nommer]);

  /** Admin (supervision M2) : l'état M2 se lit sans le détail de l'incident. */
  const chargerM2 = useCallback(async (n: string) => {
    const m2 = await appeler<Incident["notification_m2"] & { reference_s2: string | null }>("GET", `/incidents/${encodeURIComponent(n)}/notifications-m2`);
    setDonnees((d) => ({
      ...d,
      incidents: d.incidents.map((i) => (i.numero === n ? { ...i, notification_m2: { ...m2, reference_s2: m2.reference_s2 ?? undefined } } : i)),
    }));
  }, []);

  /** Lecture d'une page : squelette pendant le chargement, erreur à la place de la page. */
  const chargerPage = useCallback(async (lecture: () => Promise<unknown>, squelette = true) => {
    setErreurPage(null);
    if (squelette) setChargement(true);
    try {
      await lecture();
    } catch (e) {
      if (e instanceof ErreurHttp && e.erreur.status !== 401) setErreurPage(e.erreur);
    } finally {
      setChargement(false);
    }
  }, []);

  const lectureDePage = useCallback((p: string, n: string, e: Espace) => {
    if ((p === "incident" || p === "incident-rssi") && n) return () => chargerDetail(n);
    return () => chargerListes(e);
  }, [chargerDetail, chargerListes]);

  /* ------------------------------------------------------------------ ouverture de session */

  const ouvrirSession = useCallback(async () => {
    const session = lireSession();
    if (!session) return;
    setChargement(true);
    try {
      const profil = await appeler<Moi>("GET", "/moi");
      // RSSI rattaché à plusieurs établissements, sans etablissement_actif : G1 attend etablissement_id
      // sur /oauth2/authorize ; S3 refuserait tout (403). On fait choisir, puis on redemande un jeton.
      if (profil.roles.includes("DECLARANT_HOPITAL") && !profil.etablissement_actif && profil.etablissements.length > 1) {
        setEtablissementsAChoisir(profil.etablissements);
        return;
      }
      setEtablissementsAChoisir(null);
      const claims = decoderClaims(session.accessToken);
      let liste: AnalysteAssignable[] = [];
      if (profil.roles.includes("ANALYSTE_CERT")) {
        liste = (await appeler<{ uid: string; nom: string | null }[]>("GET", "/analystes")).map((a) => ({ uid: a.uid, nom: a.nom ?? `uid ${a.uid}` }));
      }
      const nom = liste.find((a) => a.uid === profil.uid)?.nom ?? claims.email ?? `uid ${profil.uid ?? profil.sub}`;
      const c: Compte = {
        uid: profil.uid ?? profil.sub,
        nom,
        email: claims.email ?? "",
        roles: profil.roles,
        etablissements: profil.etablissements,
        etablissement_actif: profil.etablissement_actif,
        fonction: profil.services_referent.length
          ? `Référent ${profil.services_referent.map((s) => s.service).join(", ")}`
          : (FONCTION.find(([r]) => profil.roles.includes(r))?.[1] ?? "Compte de la plateforme"),
      };
      setAnalystes(liste);
      etat.current.analystes = liste;
      etat.current.compte = c;
      setMoi(profil);
      setCompte(c);
      setSessionExpiree(false);
      const esp = espacesDuCompte(profil.roles, Boolean(profil.services_referent.length));
      if (!esp.length) {
        setPage("refuse");
        return;
      }
      setEspace(esp[0]);
      setPage(ACCUEIL[esp[0]]);
      await chargerListes(esp[0]);
    } catch (e) {
      if (e instanceof ErreurHttp && e.erreur.status !== 401) setErreurPage(e.erreur);
    } finally {
      setChargement(false);
    }
  }, [chargerListes]);

  useEffect(() => {
    let actif = true;
    traiterRetour()
      .then(() => {
        if (actif) void ouvrirSession();
      })
      .catch((e: Error) => {
        if (actif) setErreurConnexion(e.message);
      });
    return () => {
      actif = false;
    };
  }, [ouvrirSession]);

  /* Tableau de bord SOC et listes : relus toutes les 10 s, sans squelette, onglet visible seulement */
  useEffect(() => {
    if (!compte) return;
    const minuteur = window.setInterval(() => {
      if (document.visibilityState !== "visible") return;
      const { page: p, numero: n, espace: e } = etat.current;
      lectureDePage(p, n, e)().catch(() => {});
    }, CONFIG.rafraichissementMs);
    return () => window.clearInterval(minuteur);
  }, [compte, lectureDePage]);

  /* ------------------------------------------------------------------ navigation */

  const aller = (cible: string) => {
    const autorisee = pageAutorisee(espace, cible);
    setPage(autorisee ? cible : "refuse");
    if (!autorisee) return setErreurPage(null);
    void chargerPage(() => chargerListes(espace), donnees.incidents.length === 0 && donnees.recommandations.length === 0);
  };

  const recharger = () => {
    void chargerPage(lectureDePage(page, numero, espace));
  };

  const changerEspace = (e: Espace) => {
    setEspace(e);
    setPage(ACCUEIL[e]);
    void chargerPage(() => chargerListes(e));
  };

  /** null : déconnexion (révocation du jeton de rafraîchissement chez G1). */
  const connecter = (c: Compte | null, _etablissement?: string, cible?: Cible) => {
    setModale(null);
    if (!c) {
      void deconnecter();
      terminerSession(false);
      return;
    }
    if (cible && espaces.length) {
      const e = espaces.find((x) => PAGES[x].includes(cible.page)) ?? espaces[0];
      setEspace(e);
      setPage(pageAutorisee(e, cible.page) ? cible.page : ACCUEIL[e]);
    }
  };

  const ouvrirIncident = (n: string, ong = "Chronologie") => {
    setNumero(n);
    setOnglet(ong);
    if (espace === "ADMIN") {
      void executer(() => chargerM2(n));
      return;
    }
    setPage(espace === "RSSI" ? "incident-rssi" : PAGES[espace].includes("incident") ? "incident" : "refuse");
    void chargerPage(() => chargerDetail(n));
  };

  const ouvrirReco = (id: string) => {
    setRecoId(id);
    setPage("reco-detail");
    void chargerPage(async () => {
      const r = await appeler<Parameters<typeof depuisRecommandation>[0]>("GET", `/recommandations/${encodeURIComponent(id)}`);
      const reco = depuisRecommandation(r, nommer);
      setDonnees((d) => ({ ...d, recommandations: remplacerPar(d.recommandations, [reco], (x) => x.id) }));
    }, !donnees.recommandations.some((r) => r.id === id));
  };

  /** Après une action : le détail de l'incident et les listes sont relus. */
  const apresAction = async (n?: string) => {
    try {
      if (n && espace !== "ADMIN" && espace !== "REFERENT") await chargerDetail(n);
      await chargerListes(espace);
    } catch {
      /* la page affichera l'erreur à la prochaine lecture */
    }
  };

  /* ------------------------------------------------------------------ actions (une par endpoint) */

  const envoyerFichiers = async (n: string, fichiers: FichierJoint[]) => {
    for (const f of fichiers) {
      if (!f.fichier) continue;
      const formulaire = new FormData();
      formulaire.append("fichier", f.fichier, f.nom);
      await appeler("POST", `/incidents/${encodeURIComponent(n)}/pieces-jointes`, { formulaire });
    }
  };

  /** POST /incidents, puis les pièces jointes une par une (multipart). */
  const declarer = async (input: DeclarationInput) => {
    const cree = await executer(() =>
      appeler<{ numero: string }>("POST", "/incidents", {
        corps: {
          type: input.type,
          titre: input.titre,
          description: input.description,
          date_detection: input.date_detection,
          gravite_estimee: input.gravite_estimee,
          ia_id: input.ia_id || undefined,
          perimetre: input.perimetre || undefined,
        },
      }),
    );
    if (!cree) return undefined;
    const envoi = await executer(() => envoyerFichiers(cree.numero, input.fichiers));
    if (envoi === undefined && input.fichiers.some((f) => f.fichier)) toast("Incident déclaré, mais une pièce jointe a été refusée.", "error");
    setNumero(cree.numero);
    await apresAction(cree.numero);
    return cree.numero;
  };

  /** POST /incidents/{numero}/assignation · corps { "analyste_uid": "2215" } (absent = soi-même) */
  const assigner = async (numeros: string[], analysteUid = compte?.uid) => {
    const autre = analysteUid && analysteUid !== compte?.uid ? { analyste_uid: analysteUid } : {};
    for (const n of numeros) {
      const ok = await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/assignation`, { corps: autre }));
      if (ok === undefined) return false;
    }
    const nom = analystes.find((a) => a.uid === analysteUid)?.nom ?? compte?.nom;
    toast(numeros.length > 1 ? `${numeros.length} incidents assignés à ${nom}.` : `${numeros[0]} assigné à ${nom}.`);
    await apresAction(numeros.length === 1 ? numeros[0] : undefined);
    return true;
  };

  /** POST /incidents/{numero}/qualification (S3 lit S1 et met M2 en file si applicable) */
  const qualifier = async (n: string, q: QualificationInput) => {
    const r = await executer(() =>
      appeler<{ notification_m2: string }>("POST", `/incidents/${encodeURIComponent(n)}/qualification`, {
        corps: { type: q.type, gravite: q.gravite, ia_id: q.ia_id || undefined, certificat_id: q.certificat_id || undefined, perimetre: q.perimetre || undefined, justification: q.justification },
      }),
    );
    if (!r) return false;
    toast(r.notification_m2 && r.notification_m2 !== "NON_APPLICABLE" ? "Incident qualifié : notification M2 en cours d’envoi." : "Incident qualifié.");
    await apresAction(n);
    return true;
  };

  /** POST /incidents/{numero}/notifications-m2/renvoi */
  const renvoyerM2 = async (n: string) => {
    if ((await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/notifications-m2/renvoi`))) === undefined) return;
    toast("Notification M2 relancée vers S2.");
    await apresAction(n);
  };

  /** POST /incidents/{numero}/decisions-s2 : réservé au jeton système de S2, jamais appelé par le front. */
  const recevoirDecisionS2 = (_n: string, _decision: DecisionS2) => {
    toast("Les décisions sont envoyées par S2 lui-même (jeton système).", "error");
  };

  /** POST /incidents/{numero}/fausse-alerte */
  const fausseAlerte = async (n: string, justification: string) => {
    if ((await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/fausse-alerte`, { corps: { justification } }))) === undefined) return false;
    toast("Incident classé comme fausse alerte.");
    await apresAction(n);
    return true;
  };

  /** POST /incidents/{numero}/recommandations */
  const ajouterReco = async (n: string, r: RecommandationInput) => {
    const corps =
      r.destinataire_type === "GROUPE"
        ? { destinataire_type: "GROUPE", groupe: r.groupe, service: r.service, action: r.action, echeance: r.echeance }
        : { destinataire_type: "ETABLISSEMENT", etablissement_id: r.etablissement_id, action: r.action, echeance: r.echeance };
    if ((await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/recommandations`, { corps }))) === undefined) return false;
    toast("Recommandation envoyée au destinataire.");
    await apresAction(n);
    return true;
  };

  const incidentDeReco = (id: string) => donnees.recommandations.find((r) => r.id === id)?.incident_numero;

  /** PATCH /recommandations/{id} (échéance, action, ou statut ANNULEE avec commentaire) */
  const modifierReco = async (id: string, patch: Partial<Pick<Recommandation, "action" | "echeance">> & { annuler?: string }) => {
    const corps = patch.annuler ? { statut: "ANNULEE", commentaire: patch.annuler } : { action: patch.action, echeance: patch.echeance };
    if ((await executer(() => appeler("PATCH", `/recommandations/${encodeURIComponent(id)}`, { corps }))) === undefined) return false;
    toast(patch.annuler ? "Recommandation annulée." : "Recommandation modifiée.");
    await apresAction(incidentDeReco(id));
    return true;
  };

  /** POST /recommandations/{id}/confirmation */
  const confirmerReco = async (id: string, statut: Extract<StatutRecommandation, "CONFIRMEE" | "BLOQUEE">, commentaire: string) => {
    const r = await executer(() =>
      appeler<Parameters<typeof depuisRecommandation>[0]>("POST", `/recommandations/${encodeURIComponent(id)}/confirmation`, { corps: { statut, commentaire } }),
    );
    if (!r) return false;
    const reco = depuisRecommandation(r, nommer);
    setDonnees((d) => ({ ...d, recommandations: remplacerPar(d.recommandations, [reco], (x) => x.id) }));
    toast(statut === "CONFIRMEE" ? "Correction confirmée : l’analyste est informé." : "Blocage signalé à l’analyste.");
    await apresAction();
    return true;
  };

  /** POST /incidents/{numero}/cloture */
  const cloturer = async (n: string, c: Cloture) => {
    if ((await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/cloture`, { corps: { ...c, lecons: c.lecons || undefined } }))) === undefined) return false;
    toast("Incident clôturé.");
    await apresAction(n);
    return true;
  };

  /** POST /incidents/{numero}/messages */
  const envoyerMessage = async (n: string, texte: string) => {
    if ((await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/messages`, { corps: { contenu: texte } }))) === undefined) return false;
    await apresAction(n);
    return true;
  };

  /** POST /incidents/{numero}/pieces-jointes (multipart, un fichier par appel) */
  const ajouterPJ = async (n: string, fichiers: FichierJoint[]) => {
    if (!fichiers.some((f) => f.fichier)) return false;
    if ((await executer(() => envoyerFichiers(n, fichiers))) === undefined) {
      await apresAction(n);
      return false;
    }
    toast(fichiers.length > 1 ? `${fichiers.length} pièces jointes ajoutées.` : "Pièce jointe ajoutée.");
    await apresAction(n);
    return true;
  };

  /** GET /pieces-jointes/{id} : le fichier est enregistré par le navigateur. */
  const telechargerPJ = async (p: PieceJointe) => {
    await executer(() => telecharger(`/pieces-jointes/${encodeURIComponent(p.id)}`, p.nom));
  };

  /** GET /indicateurs/rapport.pdf?du=&au= (30 derniers jours par défaut, côté serveur). */
  const exporterRapport = async () => {
    await executer(() => telecharger("/indicateurs/rapport.pdf", `macert-rapport-${iso().slice(0, 10)}.pdf`, "application/pdf"));
  };

  /** POST /incidents/{numero}/audits (M4 vers S4) ; « 504 » si S4 n'a pas répondu à temps. */
  const lancerAudit = async (n: string, a: AuditInput, _scenario: "ok" | "vide" | "panne"): Promise<Audit | "504" | null> => {
    try {
      const brut = await appeler<Audit>("POST", `/incidents/${encodeURIComponent(n)}/audits`, { corps: a });
      const audit = { ...brut, lance_par: nommer(brut.lance_par) ?? brut.lance_par };
      await apresAction(n);
      return audit;
    } catch (e) {
      if (e instanceof ErreurHttp && e.erreur.status === 504) {
        await apresAction(n);
        return "504";
      }
      if (e instanceof ErreurHttp && e.erreur.status !== 401) setErreurApi(e.erreur);
      return null;
    }
  };

  /** POST /evenements : appelé par les services sources avec leur jeton système, jamais par le front. */
  const recevoirAlerte = (_a: AlerteInput) => {
    toast("Les alertes sont envoyées par les services sources (jeton système).", "error");
    return { evenement_id: "", incident_id: "", regroupe: false };
  };

  /** DELETE /incidents/{numero}/evenements/{id} : l'alerte détachée ouvre un nouvel incident. */
  const detacher = async (n: string, evtId: string) => {
    const r = await executer(() => appeler<EvenementApi>("DELETE", `/incidents/${encodeURIComponent(n)}/evenements/${encodeURIComponent(evtId)}`));
    if (!r) return;
    toast(`Alerte détachée : nouvel incident ${r.incident_id} à qualifier.`);
    await apresAction(n);
  };

  /** POST /incidents/{numero}/evenements/{id} */
  const rattacher = async (n: string, evtId: string) => {
    if ((await executer(() => appeler("POST", `/incidents/${encodeURIComponent(n)}/evenements/${encodeURIComponent(evtId)}`))) === undefined) return false;
    toast(`Alerte ${evtId} rattachée à ${n}.`);
    await apresAction(n);
    return true;
  };

  /** POST /admin/referents (le compte est vérifié chez G1 par S3) */
  const ajouterReferent = async (r: Referent) => {
    const corps = { uid: r.uid, groupe: r.groupe, service: r.service, suppleant: r.suppleant };
    if ((await executer(() => appeler("POST", "/admin/referents", { corps }))) === undefined) return false;
    toast(`Référent ${r.nom || r.uid} enregistré pour ${r.service}.`);
    await apresAction();
    return true;
  };

  /** DELETE /admin/referents/{uid} (tous ses services) */
  const supprimerReferent = async (uid: string) => {
    if ((await executer(() => appeler("DELETE", `/admin/referents/${encodeURIComponent(uid)}`))) === undefined) return;
    toast("Référent retiré.");
    await apresAction();
  };

  /** PUT /admin/sources/{service} */
  const basculerSource = async (service: SourceService) => {
    const actuelle = donnees.sources.find((s) => s.service === service);
    const corps = { active: !actuelle?.active };
    if ((await executer(() => appeler("PUT", `/admin/sources/${encodeURIComponent(service)}`, { corps }))) === undefined) return;
    toast(`Source ${service} ${corps.active ? "activée" : "désactivée"}.`);
    await apresAction();
  };

  const actualiser = useCallback(async () => {
    const { page: p, numero: n, espace: e } = etat.current;
    await chargerPage(lectureDePage(p, n, e), false);
  }, [chargerPage, lectureDePage]);

  const sansEffet = useMemo(() => () => {}, []);

  return {
    ...donnees,
    modeReel: true as boolean,
    erreurConnexion,
    seConnecterG1: () => {
      setErreurConnexion(null);
      void demarrerConnexion();
    },
    etablissementsAChoisir,
    /** Le jeton sans établissement actif est abandonné (refresh révoqué) ; la session G1 évite une nouvelle saisie. */
    choisirEtablissement: (id: string) => {
      setErreurConnexion(null);
      void deconnecter().then(() => demarrerConnexion(id));
    },
    actualiser,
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
    s2Indisponible: false,
    setS2Indisponible: sansEffet,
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
    reinitialiser: () => toast(`Mode réel : rien à réinitialiser (${ESPACE_LIBELLE[espace]}).`),
    echeanceParDefaut: (g: Gravite) => iso(Date.now() + ECHEANCE_RECO_MIN[g] * MINUTE),
  };
}
