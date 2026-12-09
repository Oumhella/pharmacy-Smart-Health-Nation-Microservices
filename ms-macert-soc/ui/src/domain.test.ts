import { describe, expect, it } from "vitest";
import { creerDonnees } from "./data";
import {
  EVENEMENT_VERS_INCIDENT,
  SOURCES,
  actionPermise,
  delaiQualificationMin,
  espacesDuCompte,
  m2Applicable,
  sourcesAffichees,
  statutApresRecommandations,
} from "./domain";
import { incidentPourRegroupement } from "./store";

describe("délais (§9.2)", () => {
  it("qualification sous 30 min si critique, 4 h sinon", () => {
    expect(delaiQualificationMin("CRITIQUE")).toBe(30);
    expect(delaiQualificationMin("GRAVE")).toBe(240);
  });
});

describe("machine d'états (§9.7)", () => {
  it("seul un incident DECLARE peut être qualifié ou classé fausse alerte", () => {
    expect(actionPermise("qualifier", "DECLARE", [])).toBe(true);
    expect(actionPermise("qualifier", "CLOS", [])).not.toBe(true);
    expect(actionPermise("fausse-alerte", "QUALIFIE", [])).not.toBe(true);
  });
  it("clôture refusée tant qu'une recommandation est A_FAIRE ou BLOQUEE", () => {
    expect(actionPermise("cloturer", "EN_ATTENTE_CONFIRMATION", [{ statut: "A_FAIRE" }])).toContain("RECOMMANDATIONS_NON_CONFIRMEES");
    expect(actionPermise("cloturer", "EN_TRAITEMENT", [{ statut: "BLOQUEE" }])).not.toBe(true);
    expect(actionPermise("cloturer", "EN_ATTENTE_CONFIRMATION", [{ statut: "CONFIRMEE" }, { statut: "ANNULEE" }])).toBe(true);
    expect(actionPermise("cloturer", "DECLARE", [])).not.toBe(true);
  });
  it("statut automatique après les recommandations", () => {
    expect(statutApresRecommandations("EN_TRAITEMENT", [{ statut: "A_FAIRE" }])).toBe("EN_ATTENTE_CONFIRMATION");
    expect(statutApresRecommandations("EN_ATTENTE_CONFIRMATION", [{ statut: "BLOQUEE" }])).toBe("EN_TRAITEMENT");
    expect(statutApresRecommandations("DECLARE", [{ statut: "A_FAIRE" }])).toBe("DECLARE");
  });
});

describe("M2 (§10.2)", () => {
  it("INCIDENT_IA, gravité GRAVE ou CRITIQUE, ia_id renseigné", () => {
    expect(m2Applicable("INCIDENT_IA", "GRAVE", "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f")).toBe(true);
    expect(m2Applicable("INCIDENT_IA", "MOYEN", "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f")).toBe(false);
    expect(m2Applicable("INCIDENT_IA", "CRITIQUE", undefined)).toBe(false);
    expect(m2Applicable("RANCONGICIEL", "CRITIQUE", "3f2b6c1e-8a4d-4b7e-9c11-0a1b2c3d4e5f")).toBe(false);
  });
});

describe("porte commune (§11)", () => {
  it("chaque type d'alerte d'une source a un type d'incident (§18.4)", () => {
    for (const def of Object.values(SOURCES)) for (const t of def.types) expect(EVENEMENT_VERS_INCIDENT[t]).toBeTruthy();
  });
  it("ms-pharmacy-sentinel est G2 et ms-mdp-clinique est G4 (S4)", () => {
    expect(SOURCES["ms-pharmacy-sentinel"].groupe).toBe("G2");
    expect(SOURCES["ms-mdp-clinique"].groupe).toBe("G4");
  });
  it("sources affichées : G1 et G4, plus une source réactivée dès sa première alerte", () => {
    expect(sourcesAffichees([])).toEqual(["ms-identite-ins", "ms-ia-fraude", "ms-mdp-clinique"]);
    expect(sourcesAffichees([{ source: "ms-citizen-multilingual" }])).toContain("ms-citizen-multilingual");
  });
  it("regroupe sur le même compte dans la fenêtre de 2 h", () => {
    const d = creerDonnees();
    expect(incidentPourRegroupement({ compte_uid: "3305", cible: "COMPTE" }, d.incidents, d.evenements)?.numero).toBe("INC-2026-0571");
  });
  it("ne regroupe pas au-delà de 2 h, ni sur une cible sans identifiant", () => {
    const d = creerDonnees();
    expect(incidentPourRegroupement({ compte_uid: "1042", cible: "COMPTE" }, d.incidents, d.evenements)).toBeUndefined();
    expect(incidentPourRegroupement({ compte_uid: null, cible: "COMPTE" }, d.incidents, d.evenements)).toBeUndefined();
  });
  it("ne regroupe jamais dans un incident clos ou en fausse alerte", () => {
    const d = creerDonnees();
    const termine = d.incidents.find((i) => (i.statut === "CLOS" || i.statut === "FAUSSE_ALERTE") && i.evenements.length > 0)!;
    const evt = d.evenements.find((e) => e.evenement_id === termine.evenements[0])!;
    const juste_apres = new Date(evt.recu_le).getTime() + 10 * 60_000;
    expect(incidentPourRegroupement({ compte_uid: evt.compte_uid, cible: evt.cible }, d.incidents, d.evenements, juste_apres)).toBeUndefined();
  });
});

describe("rôles (§5)", () => {
  it("le référent n'a pas de rôle G1 dédié", () => {
    expect(espacesDuCompte(["AGENT_AGENCE"], true)).toEqual(["REFERENT"]);
    expect(espacesDuCompte(["PATIENT"], false)).toEqual([]);
    expect(espacesDuCompte(["ANALYSTE_CERT", "SUPER_ADMIN"], false)).toEqual(["ANALYSTE", "ADMIN"]);
  });
});

describe("cohérence des données de démo", () => {
  it("chaque alerte pointe vers un incident qui la liste", () => {
    const d = creerDonnees();
    for (const e of d.evenements) expect(d.incidents.find((i) => i.numero === e.incident_id)?.evenements).toContain(e.evenement_id);
  });
  it("les statuts respectent les recommandations", () => {
    const d = creerDonnees();
    for (const i of d.incidents.filter((x) => x.statut === "EN_ATTENTE_CONFIRMATION" || x.statut === "EN_TRAITEMENT")) {
      const recos = d.recommandations.filter((r) => r.incident_numero === i.numero);
      expect(statutApresRecommandations(i.statut, recos)).toBe(i.statut);
    }
  });
});
