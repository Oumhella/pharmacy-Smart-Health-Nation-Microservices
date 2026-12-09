import { describe, expect, it } from "vitest";
import {
  normaliserBarres,
  normaliserCourbe,
  normaliserKpi,
  normaliserRepli,
  normaliserTableau,
  normaliserTexte,
} from "./normalizers";

describe("normaliserKpi", () => {
  it("extrait valeur, unite, numerateur, denominateur, periode, effectif et date", () => {
    const res = normaliserKpi({
      valeur: 75,
      unite: "%",
      numerateur: 3,
      denominateur: 4,
      periode: "2026-12",
      effectif: 120,
      date: "2026-12-06",
    });
    expect(res).toEqual({
      valeur: 75,
      unite: "%",
      numerateur: 3,
      denominateur: 4,
      periode: "2026-12",
      effectif: 120,
      date: "2026-12-06",
    });
  });

  it("retourne null si valeur absente", () => {
    expect(normaliserKpi({ unite: "%" })).toBeNull();
  });
});

describe("normaliserBarres", () => {
  it("accepte {categories:[texte], valeurs:[nombre]}", () => {
    const res = normaliserBarres({
      categories: ["A", "B"],
      valeurs: [10, 20],
      unite: "dossiers",
    });
    expect(res).toEqual({
      items: [
        { categorie: "A", valeur: 10 },
        { categorie: "B", valeur: 20 },
      ],
      unite: "dossiers",
      periode: null,
    });
  });

  it("accepte {categories:[{categorie, valeur}]}", () => {
    const res = normaliserBarres({
      categories: [
        { categorie: "RECUE", valeur: 28 },
        { categorie: "VALIDEE", valeur: 174 },
      ],
      periode: { debut_inclus: "2026-11-28", fin_exclue: "2026-12-05" },
    });
    expect(res?.items).toEqual([
      { categorie: "RECUE", valeur: 28 },
      { categorie: "VALIDEE", valeur: 174 },
    ]);
    expect(res?.periode).toEqual({ debut_inclus: "2026-11-28", fin_exclue: "2026-12-05" });
  });
});

describe("normaliserCourbe", () => {
  it("accepte {points:[{date|jour, valeur}]}", () => {
    const res = normaliserCourbe({
      points: [
        { date: "2026-12-01", valeur: 12 },
        { date: "2026-12-02", valeur: 19 },
      ],
    });
    expect(res).toEqual({
      points: [
        { label: "2026-12-01", valeur: 12 },
        { label: "2026-12-02", valeur: 19 },
      ],
      series: ["valeur"],
      unite: null,
      periode: null,
    });
  });

  it("accepte les séries multiples (ex. MERGE/SPLIT ou consultation/pharmacie)", () => {
    const res = normaliserCourbe({
      points: [
        { jour: "2026-11-28", consultation: 72, pharmacie: 63 },
        { jour: "2026-11-29", consultation: 38, pharmacie: 41 },
      ],
    });
    expect(res?.series).toEqual(["consultation", "pharmacie"]);
    expect(res?.points).toEqual([
      { label: "2026-11-28", consultation: 72, pharmacie: 63 },
      { label: "2026-11-29", consultation: 38, pharmacie: 41 },
    ]);
  });
});

describe("normaliserTableau", () => {
  it("accepte {colonnes, lignes} en tableaux ou objets", () => {
    const res = normaliserTableau({
      colonnes: ["statut", "total"],
      lignes: [
        ["OUVERT", 5],
        ["CLOS", 12],
      ],
    });
    expect(res).toEqual({
      colonnes: ["statut", "total"],
      lignes: [
        ["OUVERT", "5"],
        ["CLOS", "12"],
      ],
    });
  });
});

describe("normaliserTexte", () => {
  it("accepte {texte}", () => {
    expect(normaliserTexte({ texte: "Système nominal" })).toEqual({
      texte: "Système nominal",
    });
  });
});

describe("normaliserRepli", () => {
  it("produit un tableau clé/valeur pour un objet plat", () => {
    expect(normaliserRepli({ valeur: 1287 })).toEqual({
      kind: "kv",
      entries: [{ cle: "valeur", valeur: "1287" }],
    });
  });

  it("produit du JSON lisible pour une structure imbriquée", () => {
    const res = normaliserRepli({ regions: { fes: 10, rabat: 20 } });
    expect(res.kind).toBe("json");
    if (res.kind === "json") {
      expect(res.json).toContain('"fes": 10');
    }
  });
});
