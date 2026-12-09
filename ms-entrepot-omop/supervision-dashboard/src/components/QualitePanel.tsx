import { useEffect, useMemo, useState } from "react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import {
  calculerTauxAnomalies,
  regrouperAnomaliesParRegion,
  synthetiserQualite,
} from "../lib/quality";
import type { QualityReportItem } from "../types/quality";
import { Pagination, paginer } from "./Pagination";

interface QualitePanelProps {
  items: QualityReportItem[];
  loading: boolean;
  error: string | null;
  hideTitle?: boolean;
}

const PAGE_SIZE_QUALITE = 5;

export function QualitePanel({ items, loading, error, hideTitle = false }: QualitePanelProps) {
  const [regionFilter, setRegionFilter] = useState("");
  const [anomaliesOnly, setAnomaliesOnly] = useState(false);
  const [page, setPage] = useState(1);

  const regionsDisponibles = useMemo(
    () => [...new Set(items.map((i) => i.region))],
    [items],
  );

  const itemsFiltres = useMemo(
    () =>
      items.filter((item) => {
        if (regionFilter && item.region !== regionFilter) return false;
        if (anomaliesOnly && (item.defects ?? 0) <= 0) return false;
        return true;
      }),
    [items, regionFilter, anomaliesOnly],
  );

  useEffect(() => {
    setPage(1);
  }, [regionFilter, anomaliesOnly, items]);

  const itemsPage = useMemo(
    () => paginer(itemsFiltres, page, PAGE_SIZE_QUALITE),
    [itemsFiltres, page],
  );

  const synthese = useMemo(() => synthetiserQualite(itemsFiltres), [itemsFiltres]);
  const parRegion = useMemo(
    () => regrouperAnomaliesParRegion(itemsFiltres),
    [itemsFiltres],
  );

  return (
    <section className="section-block" aria-labelledby="titre-qualite">
      <div className="panel-head">
        {!hideTitle && (
          <h2 id="titre-qualite" className="section-title">
            Qualité des données
          </h2>
        )}
        {!loading && !error && items.length > 0 && (
          <div className="panel-filters">
            <label className="inline-filter">
              Région
              <select
                value={regionFilter}
                onChange={(e) => setRegionFilter(e.target.value)}
                aria-label="Filtrer les rapports qualité par région"
              >
                <option value="">Toutes</option>
                {regionsDisponibles.map((r) => (
                  <option key={r} value={r}>
                    {r}
                  </option>
                ))}
              </select>
            </label>
            <label className="checkbox-filter">
              <input
                type="checkbox"
                checked={anomaliesOnly}
                onChange={(e) => setAnomaliesOnly(e.target.checked)}
              />
              Afficher seulement les anomalies
            </label>
          </div>
        )}
      </div>

      {loading && <p className="status-msg">Chargement des rapports de qualité…</p>}
      {error && (
        <div className="alert-danger" role="alert">
          {error}
        </div>
      )}

      {!loading && !error && items.length === 0 && (
        <p className="status-msg">Aucun rapport de qualité disponible.</p>
      )}

      {!loading && !error && items.length > 0 && (
        <div className="panel-stack">
          <div className="summary-grid">
            <article className="summary-card">
              <span className="summary-label">Règles contrôlées</span>
              <strong className="summary-value">{synthese.nbRegles}</strong>
            </article>
            <article className="summary-card">
              <span className="summary-label">Total d’anomalies</span>
              <strong className="summary-value">{synthese.totalAnomalies}</strong>
            </article>
            <article className="summary-card">
              <span className="summary-label">Anomalies bloquantes</span>
              <strong className="summary-value">
                {synthese.nbBloquantes !== null ? synthese.nbBloquantes : "Non fourni"}
              </strong>
            </article>
            <article className="summary-card">
              <span className="summary-label">Dernier rapport</span>
              <strong className="summary-value summary-date">
                {synthese.derniereDate
                  ? new Date(synthese.derniereDate).toLocaleString("fr-FR")
                  : "Non fournie"}
              </strong>
            </article>
          </div>

          {parRegion.length > 0 && (
            <div className="panel-card">
              <h3 className="panel-subtitle">Anomalies par région</h3>
              <div
                className="chart-container"
                role="img"
                aria-label="Graphique en barres des anomalies par région"
              >
                <ResponsiveContainer width="100%" height={240}>
                  <BarChart data={parRegion} margin={{ top: 8, right: 16, left: 0, bottom: 8 }}>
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
                    <Bar
                      dataKey="anomalies"
                      name="Anomalies"
                      fill="var(--color-danger)"
                      radius={[4, 4, 0, 0]}
                    />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </div>
          )}

          <div className="panel-card table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Région</th>
                  <th>Table</th>
                  <th>Règle</th>
                  <th>nb_lignes</th>
                  <th>nb_anomalies</th>
                  <th>Taux d’anomalies</th>
                  <th>Statut</th>
                </tr>
              </thead>
              <tbody>
                {itemsPage.length === 0 ? (
                  <tr>
                    <td colSpan={7}>Aucune ligne ne correspond aux filtres.</td>
                  </tr>
                ) : (
                  itemsPage.map((item, idx) => {
                    const taux = calculerTauxAnomalies(item.total, item.defects);
                    const estBloquant = item.bloquant === true;
                    const hasDefects = (item.defects ?? 0) > 0;
                    const badgeClass =
                      estBloquant || (item.bloquant === undefined && hasDefects)
                        ? "badge-ko"
                        : "badge-ok";
                    const badgeLabel = estBloquant
                      ? "bloquant"
                      : item.bloquant === undefined && hasDefects
                        ? "anomalie"
                        : "ok";

                    return (
                      <tr key={`${item.region}-${item.table}-${item.rule}-${idx}`}>
                        <td>{item.region}</td>
                        <td>
                          <code>{item.table}</code>
                        </td>
                        <td>{item.rule}</td>
                        <td>{item.total ?? "—"}</td>
                        <td>{item.defects ?? "—"}</td>
                        <td>{taux !== null ? `${taux} %` : "—"}</td>
                        <td>
                          <span
                            className={`badge ${badgeClass}`}
                            aria-label={`Statut ${item.rule} (${item.region}) : ${badgeLabel}`}
                          >
                            {badgeLabel}
                          </span>
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
            <Pagination
              totalItems={itemsFiltres.length}
              pageSize={PAGE_SIZE_QUALITE}
              currentPage={page}
              onPageChange={setPage}
              ariaLabel="Pagination du tableau qualité"
            />
          </div>
        </div>
      )}
    </section>
  );
}
