import { useEffect, useMemo, useState } from "react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { transformerStatsVolumes } from "../lib/quality";
import type { StatsResponse } from "../types/quality";
import { Pagination, paginer } from "./Pagination";

const COULEURS_TABLES = [
  "var(--color-blue)",
  "var(--color-turquoise)",
  "var(--color-slate)",
  "var(--color-blue-strong)",
  "var(--color-danger)",
];

interface VolumesPanelProps {
  stats: StatsResponse | null;
  loading: boolean;
  error: string | null;
}

const PAGE_SIZE_VOLUMES = 5;

export function VolumesPanel({ stats, loading, error }: VolumesPanelProps) {
  const [page, setPage] = useState(1);

  const transformed = useMemo(
    () => (stats ? transformerStatsVolumes(stats) : null),
    [stats],
  );

  useEffect(() => {
    setPage(1);
  }, [stats]);

  const lignesPage = useMemo(
    () => (transformed ? paginer(transformed.lignes, page, PAGE_SIZE_VOLUMES) : []),
    [transformed, page],
  );

  return (
    <section className="section-block" aria-labelledby="titre-volumes">
      <h2 id="titre-volumes" className="section-title">
        Volumes par région
      </h2>

      {loading && <p className="status-msg">Chargement des volumes…</p>}
      {error && (
        <div className="alert-danger" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && (!transformed || transformed.lignes.length === 0) && (
        <p className="status-msg">Aucune statistique de volume disponible.</p>
      )}

      {!loading && !error && transformed && transformed.lignes.length > 0 && (
        <div className="panel-stack">
          <div className="panel-card">
            <h3 className="panel-subtitle">Répartition des lignes par région et par table</h3>
            <div
              className="chart-container"
              role="img"
              aria-label="Graphique en barres empilées des volumes par région"
            >
              <ResponsiveContainer width="100%" height={260}>
                <BarChart
                  data={transformed.chartData}
                  margin={{ top: 8, right: 16, left: 0, bottom: 8 }}
                >
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
                  <XAxis
                    dataKey="region"
                    tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }}
                  />
                  <YAxis tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: "var(--color-surface)",
                      borderColor: "var(--color-border)",
                      color: "var(--color-text)",
                    }}
                  />
                  <Legend />
                  {transformed.tables.map((table, idx) => (
                    <Bar
                      key={table}
                      dataKey={table}
                      stackId="volumes"
                      fill={COULEURS_TABLES[idx % COULEURS_TABLES.length]}
                    />
                  ))}
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>

          <div className="panel-card table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Région</th>
                  <th>Table</th>
                  <th>Nombre de lignes</th>
                </tr>
              </thead>
              <tbody>
                {lignesPage.map((row) => (
                  <tr key={`${row.region}-${row.table}`}>
                    <td>{row.region}</td>
                    <td>
                      <code>{row.table}</code>
                    </td>
                    <td>{row.lignes !== null ? row.lignes : "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination
              totalItems={transformed.lignes.length}
              pageSize={PAGE_SIZE_VOLUMES}
              currentPage={page}
              onPageChange={setPage}
              ariaLabel="Pagination du tableau des volumes"
            />
          </div>
        </div>
      )}
    </section>
  );
}
