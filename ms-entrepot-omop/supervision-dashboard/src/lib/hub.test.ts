import { describe, expect, it } from "vitest";
import {
  extraireDateHub,
  filtrerIndicateursHorsHub,
  filtrerSourcesHorsHub,
} from "./hub";
import type {
  HubEnvelope,
  SourceEtat,
  SourceIndicateurs,
} from "../types/supervision";

describe("filtrerSourcesHorsHub", () => {
  it("exclut la source hub de la liste des sources", () => {
    const sources: SourceEtat[] = [
      { source: "dpi", statut: "joignable", derniere_collecte: "2026-12-07T10:00:00Z", derniere_erreur: null, nb_elements: 3 },
      { source: "hub", statut: "joignable", derniere_collecte: "2026-12-07T10:00:00Z", derniere_erreur: null, nb_elements: 8 },
    ];
    expect(filtrerSourcesHorsHub(sources).map((s) => s.source)).toEqual(["dpi"]);
  });
});

describe("filtrerIndicateursHorsHub", () => {
  it("exclut la source hub des indicateurs de services", () => {
    const inds: SourceIndicateurs[] = [
      { source: "amo", statut: "joignable", collecte_le: "2026-12-07T10:00:00Z", elements: [] },
      { source: "hub", statut: "joignable", collecte_le: "2026-12-07T10:00:00Z", elements: [] },
    ];
    expect(filtrerIndicateursHorsHub(inds).map((g) => g.source)).toEqual(["amo"]);
  });
});

describe("extraireDateHub", () => {
  it("retourne genere_le si présente, sinon null", () => {
    const hub: HubEnvelope = {
      source: "hub",
      genere_le: "2026-12-07T19:00:00+00:00",
      elements: [],
    };
    expect(extraireDateHub(hub)).toBe("2026-12-07T19:00:00+00:00");
    expect(extraireDateHub(null)).toBeNull();
    expect(extraireDateHub({ source: "hub", genere_le: "  ", elements: [] })).toBeNull();
  });
});
