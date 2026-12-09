import { describe, expect, it } from "vitest";
import {
  calculerTauxAnomalies,
  regrouperAnomaliesParRegion,
  synthetiserQualite,
  transformerStatsVolumes,
} from "./quality";
import type { QualityReportItem } from "../types/quality";

describe("calculerTauxAnomalies", () => {
  it("calcule le pourcentage arrondi à 2 décimales", () => {
    expect(calculerTauxAnomalies(200, 5)).toBe(2.5);
    expect(calculerTauxAnomalies(3, 1)).toBe(33.33);
  });

  it("retourne null si total <= 0 ou null", () => {
    expect(calculerTauxAnomalies(0, 0)).toBeNull();
    expect(calculerTauxAnomalies(null, 2)).toBeNull();
    expect(calculerTauxAnomalies(10, null)).toBeNull();
  });
});

describe("synthetiserQualite", () => {
  it("agrège règles, anomalies, bloquants et date si présents", () => {
    const items: QualityReportItem[] = [
      {
        region: "region_fes",
        family: "completude",
        rule: "completude_person",
        table: "person",
        total: 100,
        defects: 2,
        bloquant: true,
        date: "2026-12-06T12:00:00Z",
      },
      {
        region: "region_rabat",
        family: "codage",
        rule: "codage_sexe",
        table: "person",
        total: 50,
        defects: 0,
        bloquant: false,
      },
    ];
    expect(synthetiserQualite(items)).toEqual({
      nbRegles: 2,
      totalAnomalies: 2,
      nbBloquantes: 1,
      derniereDate: "2026-12-06T12:00:00Z",
    });
  });

  it("retourne null pour bloquant et date si absents de la réponse API", () => {
    const items: QualityReportItem[] = [
      {
        region: "region_fes",
        family: "completude",
        rule: "completude_person",
        table: "person",
        total: 100,
        defects: 3,
      },
    ];
    expect(synthetiserQualite(items)).toEqual({
      nbRegles: 1,
      totalAnomalies: 3,
      nbBloquantes: null,
      derniereDate: null,
    });
  });
});

describe("regrouperAnomaliesParRegion", () => {
  it("somme les anomalies et totaux par région", () => {
    const items: QualityReportItem[] = [
      { region: "region_fes", family: "a", rule: "r1", table: "person", total: 10, defects: 2 },
      { region: "region_fes", family: "b", rule: "r2", table: "visit_occurrence", total: 20, defects: 3 },
      { region: "region_rabat", family: "a", rule: "r1", table: "person", total: 15, defects: 1 },
    ];
    expect(regrouperAnomaliesParRegion(items)).toEqual([
      { region: "region_fes", anomalies: 5, total: 30 },
      { region: "region_rabat", anomalies: 1, total: 15 },
    ]);
  });
});

describe("transformerStatsVolumes", () => {
  it("transforme les volumes par région et table pour le tableau et Recharts", () => {
    const res = transformerStatsVolumes({
      region_fes: { person: 10, measurement: 25 },
      region_rabat: { person: 5, measurement: null },
    });
    expect(res.tables).toEqual(["person", "measurement"]);
    expect(res.lignes).toEqual([
      { region: "region_fes", table: "person", lignes: 10 },
      { region: "region_fes", table: "measurement", lignes: 25 },
      { region: "region_rabat", table: "person", lignes: 5 },
      { region: "region_rabat", table: "measurement", lignes: null },
    ]);
    expect(res.chartData).toEqual([
      { region: "region_fes", person: 10, measurement: 25 },
      { region: "region_rabat", person: 5, measurement: 0 },
    ]);
  });
});
