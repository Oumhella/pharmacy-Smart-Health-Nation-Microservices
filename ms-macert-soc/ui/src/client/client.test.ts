/** Couche client du mode réel : PKCE, en-têtes, jeton rafraîchi sur 401, erreurs, pagination, conversions. */
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { challengeS256, decoderClaims, traiterRetour } from "./auth";
import { depuisDetail, type IncidentDetailApi } from "./conversion";
import { ErreurHttp, appeler, lireTout } from "./http";
import { jetonDeTest, seance } from "./testOutils";

/** Erreur affichable d'un appel qui doit échouer. */
const echecDe = (p: Promise<unknown>) =>
  p.then(
    () => {
      throw new Error("échec attendu");
    },
    (e: ErreurHttp) => e.erreur,
  );

type Appel = { url: string; init: RequestInit };
const json = (corps: unknown, status = 200) =>
  new Response(JSON.stringify(corps), { status, headers: { "Content-Type": "application/json" } });

let appels: Appel[];
const entete = (a: Appel, nom: string) => (a.init.headers as Record<string, string> | undefined)?.[nom];

beforeEach(() => {
  appels = [];
  sessionStorage.clear();
});
afterEach(() => vi.unstubAllGlobals());

function fetchSimule(repondre: (url: string, init: RequestInit) => Response) {
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init: RequestInit = {}) => {
      appels.push({ url, init });
      return repondre(url, init);
    }),
  );
}

describe("PKCE (RFC 7636)", () => {
  it("challenge S256 du vecteur de test de la RFC", async () => {
    expect(await challengeS256("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")).toBe("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
  });

  it("claims du jeton G1 lues, accents compris", () => {
    const c = decoderClaims(jetonDeTest({ sub: "s.benali@cert.ma", uid: "2210", roles: ["ANALYSTE_CERT"], etablissement_actif: "CHU_FÈS" }));
    expect(c.uid).toBe("2210");
    expect(c.etablissement_actif).toBe("CHU_FÈS");
  });

  it("retour de G1 refusé si le state ne correspond pas", async () => {
    sessionStorage.setItem("macert.pkce", JSON.stringify({ verifier: "v", state: "attendu", retour: "/" }));
    window.history.replaceState(null, "", "/auth/callback?code=abc&state=autre");
    await expect(traiterRetour()).rejects.toThrow(/state/);
    expect(window.location.search).toBe("");
  });

  it("retour de G1 : code échangé contre un jeton (client public, sans secret)", async () => {
    fetchSimule(() => json({ access_token: "a", refresh_token: "r", expires_in: 900 }));
    sessionStorage.setItem("macert.pkce", JSON.stringify({ verifier: "verif", state: "s1", retour: "/" }));
    window.history.replaceState(null, "", "/auth/callback?code=abc&state=s1");
    const s = await traiterRetour();
    expect(s?.accessToken).toBe("a");
    const corps = new URLSearchParams(appels[0].init.body as URLSearchParams);
    expect(corps.get("grant_type")).toBe("authorization_code");
    expect(corps.get("code_verifier")).toBe("verif");
    expect(corps.get("client_id")).toBe("macert-soc");
    expect(entete(appels[0], "Authorization")).toBeUndefined();
  });
});

describe("appels à S3", () => {
  it("POST : Bearer, Idempotency-Key, corrélation et JSON ; GET sans Idempotency-Key", async () => {
    seance();
    fetchSimule(() => json({ numero: "INC-2026-0001" }, 201));
    await appeler("POST", "/incidents", { corps: { titre: "x" } });
    await appeler("GET", "/incidents/INC-2026-0001");
    const [post, get] = appels;
    expect(post.url).toBe("/api/v1/macert/incidents");
    expect(entete(post, "Authorization")).toBe("Bearer jeton-1");
    expect(entete(post, "Idempotency-Key")).toMatch(/.{8,}/);
    expect(entete(post, "X-Correlation-ID")).toBeTruthy();
    expect(entete(post, "Content-Type")).toBe("application/json");
    expect(post.init.body).toBe('{"titre":"x"}');
    expect(entete(get, "Idempotency-Key")).toBeUndefined();
  });

  it("401 : jeton rafraîchi une fois, même appel rejoué avec la même Idempotency-Key", async () => {
    seance();
    let premier = true;
    fetchSimule((url) => {
      if (url === "/oauth2/token") return json({ access_token: "jeton-2", refresh_token: "rafraichir-2", expires_in: 900 });
      if (premier) {
        premier = false;
        return json({ status: 401, code: "UNAUTHENTICATED" }, 401);
      }
      return json({ statut: "QUALIFIE" });
    });
    await appeler("POST", "/incidents/INC-1/qualification", { corps: {} });
    const s3 = appels.filter((a) => a.url.startsWith("/api"));
    expect(s3).toHaveLength(2);
    expect(entete(s3[1], "Authorization")).toBe("Bearer jeton-2");
    expect(entete(s3[1], "Idempotency-Key")).toBe(entete(s3[0], "Idempotency-Key"));
    const refresh = new URLSearchParams(appels.find((a) => a.url === "/oauth2/token")!.init.body as URLSearchParams);
    expect(refresh.get("grant_type")).toBe("refresh_token");
    expect(refresh.get("refresh_token")).toBe("rafraichir-1");
  });

  it("erreurs du §15 traduites pour l'écran", async () => {
    seance();
    fetchSimule(() => json({ status: 400, error: "Bad Request", code: "VALIDATION_ERROR", message: "Requête invalide.", details: [{ field: "titre", message: "Obligatoire." }] }, 400));
    const e400 = await echecDe(appeler("POST", "/incidents", { corps: {} }));
    expect(e400.code).toBe("VALIDATION_ERROR");
    expect(e400.conseil).toBe("titre : Obligatoire.");
    expect(e400.rejouable).toBe(false);

    fetchSimule(() => json({ status: 409, code: "CONFLIT_VERSION", message: "Modifié." }, 409));
    const e409 = await echecDe(appeler("POST", "/incidents/X/cloture", { corps: {} }));
    expect(e409.titre).toBe("L’incident a été modifié entre-temps");

    fetchSimule(() => {
      throw new TypeError("Failed to fetch");
    });
    const reseau = await echecDe(appeler("GET", "/incidents"));
    expect(reseau.status).toBe(503);
    expect(reseau.rejouable).toBe(true);
  });

  it("lecture de toutes les pages (format { content, page, size, total })", async () => {
    seance();
    fetchSimule((url) => {
      const page = Number(new URL(url, "http://x").searchParams.get("page"));
      const content = Array.from({ length: page === 0 ? 100 : 30 }, (_, k) => ({ id: page * 100 + k }));
      return json({ content, page, size: 100, total: 130 });
    });
    const tout = await lireTout<{ id: number }>("/recommandations?statut=A_FAIRE");
    expect(tout).toHaveLength(130);
    expect(appels[1].url).toBe("/api/v1/macert/recommandations?statut=A_FAIRE&page=1&size=100");
  });
});

describe("conversions", () => {
  it("uid remplacés par les noms, champs réservés au CERT absents pour le RSSI", () => {
    const detail = {
      numero: "INC-2026-0001", type: "RANCONGICIEL", titre: "Postes chiffrés", description: "d", gravite: "GRAVE",
      gravite_estimee: "MOYEN", statut: "QUALIFIE", etablissement_id: "CHU_TETOUAN", origine: "DECLARATION",
      declarant: "1187", date_detection: "2026-12-01T08:00:00Z", date_declaration: "2026-12-01T08:10:00Z",
      echeance_qualification: "2026-12-01T12:10:00Z", en_retard: false, date_qualification: "2026-12-01T09:00:00Z",
      analyste: "2210", ia_id: null, certificat_id: null, perimetre: null, compte_uid: null, cible: null,
      justification: "ok", evenements: null, notification_m2: null, decision_s2: null, decisions_s2: [],
      historique: [{ date: "2026-12-01T08:10:00Z", auteur: "2210", libelle: "Qualifié", automatique: false, interne: false }],
      messages: [{ auteur: "1187", role: "DECLARANT_HOPITAL", contenu: "Bonjour", date: "2026-12-01T08:20:00Z" }],
      audits: [], pieces_jointes: [],
      recommandations: [{ id: "REC-1", incident_numero: "INC-2026-0001", gravite: "GRAVE", destinataire_type: "ETABLISSEMENT", groupe: null, service: null, etablissement_id: "CHU_TETOUAN", action: "Isoler", contexte: null, echeance: "2026-12-02T08:00:00Z", statut: "A_FAIRE", en_retard: false, cree_le: "2026-12-01T09:00:00Z", cree_par: "2210", commentaire: null, confirme_par: null, confirme_le: null }],
      cloture: null,
    } as unknown as IncidentDetailApi;
    const noms: Record<string, string> = { "2210": "Salma Benali" };
    const { incident, recommandations } = depuisDetail(detail, (uid) => (uid ? noms[uid] : undefined));
    expect(incident.analyste).toBe("Salma Benali");
    expect(incident.declarant).toBe("uid 1187");
    expect(incident.historique[0].auteur).toBe("Salma Benali");
    expect(incident.notification_m2.statut).toBe("NON_APPLICABLE");
    expect(incident.evenements).toEqual([]);
    expect(recommandations[0].groupe).toBeUndefined();
    expect(recommandations[0].cree_par).toBe("Salma Benali");
  });
});
