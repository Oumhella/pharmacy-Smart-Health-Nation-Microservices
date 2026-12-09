import type {
  HubEnvelope,
  SourceEtat,
  SourceIndicateurs,
} from "../types/supervision";

export function filtrerSourcesHorsHub(sources: SourceEtat[]): SourceEtat[] {
  return sources.filter((s) => s.source !== "hub");
}

export function filtrerIndicateursHorsHub(
  indicateurs: SourceIndicateurs[],
): SourceIndicateurs[] {
  return indicateurs.filter((g) => g.source !== "hub");
}

export function extraireDateHub(hub: HubEnvelope | null): string | null {
  if (!hub || typeof hub.genere_le !== "string" || !hub.genere_le.trim()) {
    return null;
  }
  return hub.genere_le;
}
