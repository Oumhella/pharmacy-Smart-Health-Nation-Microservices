export interface PeriodeObjet {
  debut_inclus?: string;
  fin_exclue?: string;
}

export interface KpiNormalise {
  valeur: number | string;
  unite: string | null;
  numerateur: number | null;
  denominateur: number | null;
  periode: string | PeriodeObjet | null;
  effectif: number | null;
  date: string | null;
}

export interface BarreItem {
  categorie: string;
  valeur: number;
}

export interface BarresNormalisees {
  items: BarreItem[];
  unite: string | null;
  periode: string | PeriodeObjet | null;
}

export interface PointCourbe {
  label: string;
  [serie: string]: string | number;
}

export interface CourbeNormalisee {
  points: PointCourbe[];
  series: string[];
  unite: string | null;
  periode: string | PeriodeObjet | null;
}

export interface TableauNormalise {
  colonnes: string[];
  lignes: string[][];
}

export interface TexteNormalise {
  texte: string;
}

export type RepliNormalise =
  | { kind: "kv"; entries: Array<{ cle: string; valeur: string }> }
  | { kind: "json"; json: string };

function isRecord(val: unknown): val is Record<string, unknown> {
  return typeof val === "object" && val !== null && !Array.isArray(val);
}

function extrairePeriode(raw: unknown): string | PeriodeObjet | null {
  if (typeof raw === "string" && raw.trim()) return raw;
  if (isRecord(raw)) {
    const debut = typeof raw.debut_inclus === "string" ? raw.debut_inclus : undefined;
    const fin = typeof raw.fin_exclue === "string" ? raw.fin_exclue : undefined;
    if (debut || fin) return { debut_inclus: debut, fin_exclue: fin };
  }
  return null;
}

export function normaliserKpi(donnees: unknown): KpiNormalise | null {
  if (!isRecord(donnees)) return null;
  const val = donnees.valeur;
  if (typeof val !== "number" && typeof val !== "string") return null;

  return {
    valeur: val,
    unite: typeof donnees.unite === "string" ? donnees.unite : null,
    numerateur: typeof donnees.numerateur === "number" ? donnees.numerateur : null,
    denominateur: typeof donnees.denominateur === "number" ? donnees.denominateur : null,
    periode: extrairePeriode(donnees.periode),
    effectif: typeof donnees.effectif === "number" ? donnees.effectif : null,
    date: typeof donnees.date === "string" ? donnees.date : null,
  };
}

export function normaliserBarres(donnees: unknown): BarresNormalisees | null {
  if (!isRecord(donnees)) return null;
  const rawCats = donnees.categories;
  if (!Array.isArray(rawCats) || rawCats.length === 0) return null;

  const items: BarreItem[] = [];

  if (typeof rawCats[0] === "string") {
    const rawVals = donnees.valeurs;
    if (!Array.isArray(rawVals) || rawVals.length !== rawCats.length) return null;
    for (let i = 0; i < rawCats.length; i++) {
      const c = rawCats[i];
      const v = rawVals[i];
      if (typeof c !== "string" || typeof v !== "number") return null;
      items.push({ categorie: c, valeur: v });
    }
  } else if (isRecord(rawCats[0])) {
    for (const entry of rawCats) {
      if (!isRecord(entry)) return null;
      const c = entry.categorie;
      const v = entry.valeur;
      if (typeof c !== "string" || typeof v !== "number") return null;
      items.push({ categorie: c, valeur: v });
    }
  } else {
    return null;
  }

  return {
    items,
    unite: typeof donnees.unite === "string" ? donnees.unite : null,
    periode: extrairePeriode(donnees.periode),
  };
}

export function normaliserCourbe(donnees: unknown): CourbeNormalisee | null {
  if (!isRecord(donnees)) return null;
  const rawPoints = donnees.points;
  if (!Array.isArray(rawPoints) || rawPoints.length === 0) return null;

  const seriesSet = new Set<string>();
  const points: PointCourbe[] = [];

  for (const pt of rawPoints) {
    if (!isRecord(pt)) return null;
    const rawLabel = pt.date ?? pt.jour;
    if (typeof rawLabel !== "string") return null;

    const pointObj: PointCourbe = { label: rawLabel };
    let hasNumeric = false;

    for (const [k, v] of Object.entries(pt)) {
      if (k === "date" || k === "jour") continue;
      if (typeof v === "number") {
        seriesSet.add(k);
        pointObj[k] = v;
        hasNumeric = true;
      }
    }

    if (!hasNumeric) return null;
    points.push(pointObj);
  }

  if (seriesSet.size === 0) return null;

  return {
    points,
    series: [...seriesSet],
    unite: typeof donnees.unite === "string" ? donnees.unite : null,
    periode: extrairePeriode(donnees.periode),
  };
}

export function normaliserTableau(donnees: unknown): TableauNormalise | null {
  if (!isRecord(donnees)) return null;
  const rawCols = donnees.colonnes;
  const rawRows = donnees.lignes;
  if (!Array.isArray(rawCols) || !Array.isArray(rawRows)) return null;
  if (!rawCols.every((c) => typeof c === "string")) return null;

  const colonnes = rawCols;
  const lignes: string[][] = rawRows.map((row) => {
    if (Array.isArray(row)) {
      return colonnes.map((_, idx) => formatCell(row[idx]));
    }
    if (isRecord(row)) {
      return colonnes.map((col) => formatCell(row[col]));
    }
    return [formatCell(row)];
  });

  return { colonnes, lignes };
}

export function normaliserTexte(donnees: unknown): TexteNormalise | null {
  if (!isRecord(donnees)) return null;
  if (typeof donnees.texte !== "string") return null;
  return { texte: donnees.texte };
}

export function normaliserRepli(donnees: unknown): RepliNormalise {
  if (isRecord(donnees)) {
    const entries = Object.entries(donnees);
    const estPlat = entries.every(
      ([, v]) =>
        v === null ||
        typeof v === "string" ||
        typeof v === "number" ||
        typeof v === "boolean",
    );
    if (estPlat && entries.length > 0) {
      return {
        kind: "kv",
        entries: entries.map(([cle, v]) => ({ cle, valeur: formatCell(v) })),
      };
    }
  }
  return {
    kind: "json",
    json: JSON.stringify(donnees, null, 2) ?? String(donnees),
  };
}

function formatCell(val: unknown): string {
  if (val === null || val === undefined) return "—";
  if (typeof val === "object") return JSON.stringify(val);
  return String(val);
}
