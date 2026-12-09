import type { QualityReportItem, StatsResponse } from "../types/quality";

export interface SyntheseQualite {
  nbRegles: number;
  totalAnomalies: number;
  nbBloquantes: number | null;
  derniereDate: string | null;
}

export interface AnomaliesRegion {
  region: string;
  anomalies: number;
  total: number;
}

export interface VolumeLigne {
  region: string;
  table: string;
  lignes: number | null;
}

export interface VolumesTransformes {
  tables: string[];
  lignes: VolumeLigne[];
  chartData: Array<Record<string, string | number>>;
}

export function calculerTauxAnomalies(
  total: number | null,
  defects: number | null,
): number | null {
  if (total === null || defects === null || total <= 0) {
    return null;
  }
  return Number(((defects / total) * 100).toFixed(2));
}

export function synthetiserQualite(items: QualityReportItem[]): SyntheseQualite {
  let totalAnomalies = 0;
  let hasBloquant = false;
  let nbBloquantes = 0;
  let derniereDate: string | null = null;

  for (const item of items) {
    totalAnomalies += item.defects ?? 0;
    if (typeof item.bloquant === "boolean") {
      hasBloquant = true;
      if (item.bloquant && (item.defects ?? 0) > 0) {
        nbBloquantes += 1;
      }
    }
    if (!derniereDate && typeof item.date === "string" && item.date.trim()) {
      derniereDate = item.date;
    }
  }

  return {
    nbRegles: items.length,
    totalAnomalies,
    nbBloquantes: hasBloquant ? nbBloquantes : null,
    derniereDate,
  };
}

export function regrouperAnomaliesParRegion(
  items: QualityReportItem[],
): AnomaliesRegion[] {
  const map = new Map<string, AnomaliesRegion>();
  for (const item of items) {
    const existing = map.get(item.region) ?? {
      region: item.region,
      anomalies: 0,
      total: 0,
    };
    existing.anomalies += item.defects ?? 0;
    existing.total += item.total ?? 0;
    map.set(item.region, existing);
  }
  return [...map.values()];
}

export function transformerStatsVolumes(stats: StatsResponse): VolumesTransformes {
  const tablesSet = new Set<string>();
  const lignes: VolumeLigne[] = [];
  const chartData: Array<Record<string, string | number>> = [];

  for (const [region, tablesMap] of Object.entries(stats)) {
    const point: Record<string, string | number> = { region };
    for (const [table, count] of Object.entries(tablesMap)) {
      tablesSet.add(table);
      lignes.push({ region, table, lignes: count });
      point[table] = count ?? 0;
    }
    chartData.push(point);
  }

  return {
    tables: [...tablesSet],
    lignes,
    chartData,
  };
}
