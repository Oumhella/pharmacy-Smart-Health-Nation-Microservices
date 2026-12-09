/** Front définitif (VITE_MODE_API=reel) : écrans alimentés par S3, actions envoyées avec jeton et Idempotency-Key. */
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import { navigation } from "./client/auth";
import { jetonDeTest, seance } from "./client/testOutils";

type Appel = { methode: string; chemin: string; entetes: Record<string, string>; corps: unknown };

const maintenant = Date.now();
const il = (min: number) => new Date(maintenant - min * 60_000).toISOString();

const RESUME = {
  numero: "INC-2026-0001", type: "COMPTE_COMPROMIS", titre: "Compte partagé aux urgences", gravite: "GRAVE", statut: "DECLARE",
  etablissement_id: "CHU_TETOUAN", origine: "DECLARATION", date_declaration: il(30), echeance_qualification: il(-210),
  en_retard: false, analyste: null, notification_m2: "NON_APPLICABLE",
};

function detail(statut: string) {
  return {
    ...RESUME, statut, description: "Même session ouverte sur 3 postes.", gravite_estimee: "GRAVE", declarant: "1187",
    date_detection: il(40), date_qualification: statut === "DECLARE" ? null : il(1), analyste: statut === "DECLARE" ? null : "2210",
    ia_id: null, certificat_id: null, perimetre: "Urgences", compte_uid: null, cible: null, justification: null, evenements: [],
    notification_m2: { statut: "NON_APPLICABLE", tentatives: 0 }, decision_s2: null, decisions_s2: [],
    historique: [{ date: il(30), auteur: "1187", libelle: "Incident déclaré", automatique: false, interne: false }],
    messages: [], audits: [], pieces_jointes: [], recommandations: [], cloture: null,
  };
}

const RECO = {
  id: "REC-2026-0001", incident_numero: "INC-2026-0001", gravite: "GRAVE", destinataire_type: "GROUPE", groupe: "G1", service: "ms-identite-ins",
  etablissement_id: null, action: "Suspendre le compte partagé", contexte: "Compte partagé aux urgences", echeance: il(-600), statut: "A_FAIRE",
  en_retard: false, cree_le: il(20), cree_par: "2210", commentaire: null, confirme_par: null, confirme_le: null,
};

const page = (content: unknown[]) => ({ content, page: 0, size: 100, total: content.length });

let appels: Appel[];
let statut: string;
let declare = false;
let profil: Record<string, unknown>;
let panne: { chemin: string; status: number; code: string } | null = null;

function backend(url: string, init: RequestInit = {}): Response {
  const methode = init.method ?? "GET";
  const u = new URL(url, "http://localhost");
  const entetes = (init.headers ?? {}) as Record<string, string>;
  const corps = typeof init.body === "string" ? JSON.parse(init.body) : init.body;
  appels.push({ methode, chemin: u.pathname + u.search, entetes, corps });
  const ok = (c: unknown, s = 200) => new Response(JSON.stringify(c), { status: s, headers: { "Content-Type": "application/json" } });
  if (u.pathname === "/oauth2/token") return ok({ error: "invalid_grant" }, 400);
  const p = u.pathname.replace("/api/v1/macert", "");
  if (panne && p === panne.chemin)
    return ok({ status: panne.status, error: "", code: panne.code, message: panne.code, path: u.pathname, timestamp: il(0) }, panne.status);
  if (p === "/moi") return profil.erreur ? ok({ status: 401, code: "UNAUTHENTICATED" }, 401) : ok(profil);
  if (p === "/analystes") return ok([{ uid: "2210", nom: "Salma Benali" }, { uid: "2215", nom: "Omar Chraibi" }]);
  if (p === "/incidents" && methode === "GET")
    return ok(page([
      ...(declare ? [{ ...RESUME, numero: "INC-2026-0002", titre: "Postes chiffrés" }] : []),
      { ...RESUME, statut, analyste: statut === "DECLARE" ? null : "2210" },
    ]));
  if (p === "/recommandations" && profil.uid === "2047") return ok(page([RECO]));
  if (p === "/recommandations/REC-2026-0001/confirmation") return ok({ ...RECO, statut: "CONFIRMEE", commentaire: (corps as { commentaire: string }).commentaire, confirme_par: "2047", confirme_le: il(0) });
  if (p === "/recommandations" || p === "/evenements") return ok(page([]));
  if (p === "/incidents/INC-2026-0001") return ok(detail(statut));
  if (p === "/incidents/INC-2026-0001/qualification") {
    statut = "QUALIFIE";
    return ok({ numero: "INC-2026-0001", statut, notification_m2: "NON_APPLICABLE" });
  }
  if (p === "/incidents" && methode === "POST") {
    declare = true;
    return ok({ numero: "INC-2026-0002", statut: "DECLARE", etablissement_id: "CHU_TETOUAN" }, 201);
  }
  if (p === "/incidents/INC-2026-0002/pieces-jointes") return ok({ id: "PJ-0002-1", nom: "trace.log", taille_ko: 1 }, 201);
  if (p === "/incidents/INC-2026-0002") return ok({ ...detail("DECLARE"), numero: "INC-2026-0002", titre: "Postes chiffrés" });
  if (p === "/admin/referents") return ok([{ uid: "2047", nom: null, groupe: "G1", service: "ms-identite-ins", suppleant: false }]);
  if (p === "/admin/sources") return ok([{ service: "ms-ia-fraude", groupe: "G1", active: true, derniere_alerte: null, types_autorises: [] }]);
  return ok({ status: 404, code: "RESSOURCE_INCONNUE", message: "?" }, 404);
}

beforeEach(() => {
  appels = [];
  statut = "DECLARE";
  declare = false;
  panne = null;
  profil = { sub: "s.benali@cert.ma", uid: "2210", roles: ["ANALYSTE_CERT"], etablissements: [], etablissement_actif: null, services_referent: [] };
  sessionStorage.clear();
  window.history.replaceState(null, "", "/");
  vi.stubGlobal("fetch", vi.fn(async (url: string, init?: RequestInit) => backend(url, init)));
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const titre = (t: string) => waitFor(() => expect(document.querySelector(".page-title")?.textContent).toBe(t));

const menu = (libelle: string) =>
  fireEvent.click(Array.from(document.querySelectorAll<HTMLButtonElement>("nav .nav-item")).find((b) => b.textContent === libelle)!);

describe("mode réel", () => {
  it("sans session : connexion G1, aucun appel à S3", () => {
    render(<App modeReel />);
    expect(screen.getByText("Se connecter avec Smart Health ID")).toBeTruthy();
    expect(appels).toHaveLength(0);
  });

  it("analyste : espace ouvert d'après GET /moi, données lues dans S3, outils de démo masqués", async () => {
    seance(jetonDeTest({ sub: "s.benali@cert.ma", uid: "2210", email: "s.benali@cert.ma", roles: ["ANALYSTE_CERT"] }));
    render(<App modeReel />);
    await titre("Tableau de bord SOC");
    expect(document.querySelector(".user-meta")?.textContent).toContain("Salma Benali");
    expect(screen.queryByText("Démo : compte")).toBeNull();
    expect(screen.queryByText("Simuler une alerte entrante")).toBeNull();
    expect(appels.map((a) => a.chemin)).toEqual(
      expect.arrayContaining(["/api/v1/macert/moi", "/api/v1/macert/analystes", "/api/v1/macert/incidents?page=0&size=100"]),
    );
    expect(appels.every((a) => a.entetes.Authorization?.startsWith("Bearer "))).toBe(true);
  });

  it("analyste : qualification envoyée à S3 puis incident relu", async () => {
    seance(jetonDeTest({ sub: "s.benali@cert.ma", uid: "2210", roles: ["ANALYSTE_CERT"] }));
    render(<App modeReel />);
    await titre("Tableau de bord SOC");
    menu("File des incidents");
    fireEvent.click(await screen.findByText("INC-2026-0001"));
    fireEvent.click(await screen.findByText("Qualifier l’incident"));
    fireEvent.change(screen.getByPlaceholderText("Pourquoi ce type et cette gravité ?"), { target: { value: "Compte partagé confirmé" } });
    fireEvent.click(screen.getByText("Qualifier"));

    await waitFor(() => expect(document.querySelector(".head-badges")?.textContent).toContain("Qualifié"));
    const post = appels.find((a) => a.methode === "POST")!;
    expect(post.chemin).toBe("/api/v1/macert/incidents/INC-2026-0001/qualification");
    expect(post.entetes["Idempotency-Key"]).toBeTruthy();
    expect(post.corps).toMatchObject({ type: "COMPTE_COMPROMIS", gravite: "GRAVE", justification: "Compte partagé confirmé" });
    expect(Object.keys(post.corps as object)).not.toContain("ia_id");
  });

  it("administration : supervision M2 lue avec m2=true", async () => {
    profil = { sub: "admin@sante.ma", uid: "1001", roles: ["SUPER_ADMIN"], etablissements: [], etablissement_actif: null, services_referent: [] };
    seance(jetonDeTest({ sub: "admin@sante.ma", uid: "1001", email: "admin@sante.ma", roles: ["SUPER_ADMIN"] }));
    render(<App modeReel />);
    expect(await screen.findByText(/ms-identite-ins/)).toBeTruthy();
    expect(appels.map((a) => a.chemin)).toEqual(expect.arrayContaining(["/api/v1/macert/incidents?m2=true&page=0&size=100", "/api/v1/macert/admin/sources"]));
    expect(appels.map((a) => a.chemin)).not.toContain("/api/v1/macert/analystes");
  });

  it("jeton refusé et non renouvelable : retour à la connexion avec un message", async () => {
    profil = { erreur: true };
    seance(jetonDeTest({ sub: "x", uid: "1" }));
    render(<App modeReel />);
    expect(await screen.findByText(/Votre session a expiré/)).toBeTruthy();
    expect(sessionStorage.getItem("macert.session")).toBeNull();
  });

  it("RSSI : déclaration envoyée à S3, puis la pièce jointe en multipart", async () => {
    profil = { sub: "y.idrissi@chu.ma", uid: "1187", roles: ["DECLARANT_HOPITAL"], etablissements: ["CHU_TETOUAN"], etablissement_actif: "CHU_TETOUAN", services_referent: [] };
    seance(jetonDeTest({ sub: "y.idrissi@chu.ma", uid: "1187", email: "y.idrissi@chu.ma", roles: ["DECLARANT_HOPITAL"] }));
    render(<App modeReel />);
    await waitFor(() => expect(document.querySelector(".page-title")).not.toBeNull());
    menu("Déclarer un incident");
    fireEvent.click(screen.getByText("Rançongiciel"));
    fireEvent.click(screen.getByText("Suivant"));
    const champs = document.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>(".form-card input, .form-card textarea");
    fireEvent.change(champs[0], { target: { value: "Postes chiffrés" } });
    fireEvent.change(champs[1], { target: { value: "2026-01-02T08:30" } });
    fireEvent.change(champs[2], { target: { value: "Accueil" } });
    fireEvent.change(champs[3], { target: { value: "Demande de rançon affichée" } });
    fireEvent.click(screen.getByText("Suivant"));
    const fichier = new File(["ligne 1"], "trace.log", { type: "text/plain" });
    fireEvent.change(document.querySelector<HTMLInputElement>("input[type=file]")!, { target: { files: [fichier] } });
    fireEvent.click(screen.getByText("Suivant"));
    fireEvent.click(screen.getByRole("checkbox"));
    fireEvent.click(screen.getByText("Envoyer la déclaration"));

    expect(await screen.findByText("Votre incident a bien été déclaré")).toBeTruthy();
    expect(screen.getByText("INC-2026-0002")).toBeTruthy();
    const posts = appels.filter((a) => a.methode === "POST");
    expect(posts[0].chemin).toBe("/api/v1/macert/incidents");
    expect(posts[0].corps).toMatchObject({ type: "RANCONGICIEL", titre: "Postes chiffrés", gravite_estimee: "MOYEN", perimetre: "Accueil" });
    expect(posts[1].chemin).toBe("/api/v1/macert/incidents/INC-2026-0002/pieces-jointes");
    expect((posts[1].corps as FormData).get("fichier")).toBeInstanceOf(File);
    expect(posts[1].entetes["Idempotency-Key"]).not.toBe(posts[0].entetes["Idempotency-Key"]);
  });

  it("RSSI de plusieurs établissements sans établissement actif : choix, puis nouveau jeton G1 avec etablissement_id", async () => {
    const aller = vi.spyOn(navigation, "aller").mockImplementation(() => {});
    profil = { sub: "n.amrani@chu.ma", uid: "1190", roles: ["DECLARANT_HOPITAL"], etablissements: ["CHU_TETOUAN", "CHU_FES"], etablissement_actif: null, services_referent: [] };
    seance(jetonDeTest({ sub: "n.amrani@chu.ma", uid: "1190", roles: ["DECLARANT_HOPITAL"] }));
    render(<App modeReel />);
    await titre("Choisissez votre établissement actif");
    expect(appels.map((a) => a.chemin)).toEqual(["/api/v1/macert/moi"]);

    fireEvent.click(screen.getByRole("radio", { name: /CHU Hassan II de Fès/ }));
    fireEvent.click(screen.getByText("Continuer vers maCERT-Santé"));
    await waitFor(() => expect(aller).toHaveBeenCalled());
    const url = new URL(aller.mock.calls[0][0]);
    expect(url.pathname).toBe("/oauth2/authorize");
    expect(url.searchParams.get("etablissement_id")).toBe("CHU_FES");
    expect(url.searchParams.get("code_challenge_method")).toBe("S256");
    expect(appels.some((a) => a.chemin === "/oauth2/revoke")).toBe(true);
    expect(sessionStorage.getItem("macert.session")).toBeNull();
  });

  it("référent : espace ouvert grâce à GET /moi, confirmation envoyée à S3", async () => {
    profil = { sub: "k.alaoui@g1.ma", uid: "2047", roles: ["AGENT_AGENCE"], etablissements: [], etablissement_actif: null, services_referent: [{ groupe: "G1", service: "ms-identite-ins" }] };
    seance(jetonDeTest({ sub: "k.alaoui@g1.ma", uid: "2047", email: "k.alaoui@g1.ma", roles: ["AGENT_AGENCE"] }));
    render(<App modeReel />);
    fireEvent.click(await screen.findByText("Voir l’action"));
    fireEvent.change(screen.getByPlaceholderText("Ce qui a été fait, quand, par qui — ou ce qui bloque."), { target: { value: "Compte suspendu à 21:15" } });
    fireEvent.click(screen.getByRole("button", { name: "Confirmer la correction" }));
    await waitFor(() => expect(appels.some((a) => a.methode === "POST")).toBe(true));
    const post = appels.find((a) => a.methode === "POST")!;
    expect(post.chemin).toBe("/api/v1/macert/recommandations/REC-2026-0001/confirmation");
    expect(post.corps).toEqual({ statut: "CONFIRMEE", commentaire: "Compte suspendu à 21:15" });
    expect(await screen.findByText(/Correction confirmée/)).toBeTruthy();
  });

  it("analyste : incident d’IA qualifié avec l’identifiant S1 (UUID) de l’IA", async () => {
    seance(jetonDeTest({ sub: "s.benali@cert.ma", uid: "2210", roles: ["ANALYSTE_CERT"] }));
    render(<App modeReel />);
    await titre("Tableau de bord SOC");
    menu("File des incidents");
    fireEvent.click(await screen.findByText("INC-2026-0001"));
    fireEvent.click(await screen.findByText("Qualifier l’incident"));
    fireEvent.change(document.querySelectorAll<HTMLSelectElement>(".modal select")[0], { target: { value: "INCIDENT_IA" } });
    fireEvent.change(screen.getByPlaceholderText("Pourquoi ce type et cette gravité ?"), { target: { value: "IA défaillante" } });
    const champIa = screen.getByPlaceholderText("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx");
    fireEvent.change(champIa, { target: { value: "RADIOSCAN" } });
    fireEvent.click(screen.getByText("Qualifier"));
    expect(screen.getByText("Identifiant S1 (UUID) obligatoire.")).toBeTruthy();
    expect(appels.some((a) => a.methode === "POST")).toBe(false);

    fireEvent.change(champIa, { target: { value: "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f" } });
    expect(screen.getByText(/S3 lira la classe de risque de l’IA chez S1/)).toBeTruthy();
    fireEvent.click(screen.getByText("Qualifier et notifier S2"));
    await waitFor(() => expect(appels.some((a) => a.methode === "POST")).toBe(true));
    expect(appels.find((a) => a.methode === "POST")!.corps).toMatchObject({ type: "INCIDENT_IA", ia_id: "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f" });
  });

  it("409 sur une action : fenêtre d’erreur et saisie conservée", async () => {
    panne = { chemin: "/incidents/INC-2026-0001/qualification", status: 409, code: "CONFLIT_VERSION" };
    seance(jetonDeTest({ sub: "s.benali@cert.ma", uid: "2210", roles: ["ANALYSTE_CERT"] }));
    render(<App modeReel />);
    await titre("Tableau de bord SOC");
    menu("File des incidents");
    fireEvent.click(await screen.findByText("INC-2026-0001"));
    fireEvent.click(await screen.findByText("Qualifier l’incident"));
    fireEvent.change(screen.getByPlaceholderText("Pourquoi ce type et cette gravité ?"), { target: { value: "Compte partagé" } });
    fireEvent.click(screen.getByText("Qualifier"));
    expect(await screen.findByText(/L’incident a été modifié entre-temps/)).toBeTruthy();
    expect((screen.getByPlaceholderText("Pourquoi ce type et cette gravité ?") as HTMLTextAreaElement).value).toBe("Compte partagé");
  });

  it("503 sur une page : message d’indisponibilité et « Réessayer »", async () => {
    seance(jetonDeTest({ sub: "s.benali@cert.ma", uid: "2210", roles: ["ANALYSTE_CERT"] }));
    render(<App modeReel />);
    await titre("Tableau de bord SOC");
    panne = { chemin: "/evenements", status: 503, code: "SERVICE_INDISPONIBLE" };
    menu("Alertes entrantes");
    expect(await screen.findByText("maCERT-Santé est momentanément indisponible")).toBeTruthy();
    panne = null;
    fireEvent.click(screen.getByText("Réessayer"));
    await titre("Alertes entrantes");
  });
});
