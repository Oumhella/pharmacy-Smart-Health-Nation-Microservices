export interface QualityReportItem {
  region: string;
  family: string | null;
  rule: string;
  table: string;
  total: number | null;
  defects: number | null;
  error?: string;
  bloquant?: boolean;
  date?: string;
}

export type StatsResponse = Record<string, Record<string, number | null>>;
