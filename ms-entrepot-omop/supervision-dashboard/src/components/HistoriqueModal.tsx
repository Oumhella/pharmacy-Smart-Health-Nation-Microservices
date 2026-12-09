import { useEffect, useState } from "react";
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { ApiError, fetchHistorique } from "../api/client";
import type { ElementIndicateur, HistoriqueResponse } from "../types/supervision";
import { Pagination, paginer } from "./Pagination";

interface HistoriqueModalProps {
  source: string;
  element: ElementIndicateur;
  onClose: () => void;
}

function extraireValeurNumerique(donnees: unknown): number | null {
  if (typeof donnees === "number") return donnees;
  if (typeof donnees === "object" && donnees !== null && !Array.isArray(donnees)) {
    const rec = donnees as Record<string, unknown>;
    if (typeof rec.valeur === "number") return rec.valeur;
  }
  return null;
}

const PAGE_SIZE_HIST = 10;

export function HistoriqueModal({ source, element, onClose }: HistoriqueModalProps) {
  const [du, setDu] = useState("");
  const [au, setAu] = useState("");
  const [page, setPage] = useState(1);
  const [data, setData] = useState<HistoriqueResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const charger = async (duVal?: string, auVal?: string) => {
    setLoading(true);
    setError(null);
    try {
      const duIso = duVal ? new Date(duVal).toISOString() : undefined;
      const auIso = auVal ? new Date(auVal).toISOString() : undefined;
      const res = await fetchHistorique(source, element.code, duIso, auIso);
      setData(res);
      setPage(1);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Erreur lors du chargement de l'historique.");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void charger();
  }, [source, element.code]);

  const pointsCourbe =
    data?.points
      .map((pt) => {
        const val = extraireValeurNumerique(pt.donnees);
        if (val === null) return null;
        return {
          date: new Date(pt.collecte_le).toLocaleString("fr-FR"),
          valeur: val,
        };
      })
      .filter((x): x is { date: string; valeur: number } => x !== null) ?? [];

  return (
    <div className="modal-overlay" role="dialog" aria-modal="true" aria-labelledby="hist-title">
      <div className="modal-panel">
        <header className="modal-header">
          <div>
            <h2 id="hist-title">{element.libelle || element.code}</h2>
            <p className="modal-subtitle">
              Source : <strong>{source}</strong> · Code : <code>{element.code}</code>
            </p>
          </div>
          <button type="button" className="btn btn-secondary" onClick={onClose} aria-label="Fermer">
            Fermer
          </button>
        </header>

        <form
          className="filter-bar"
          onSubmit={(e) => {
            e.preventDefault();
            void charger(du, au);
          }}
        >
          <label>
            Du
            <input
              type="datetime-local"
              value={du}
              onChange={(e) => setDu(e.target.value)}
            />
          </label>
          <label>
            Au
            <input
              type="datetime-local"
              value={au}
              onChange={(e) => setAu(e.target.value)}
            />
          </label>
          <button type="submit" className="btn btn-primary">
            Filtrer
          </button>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => {
              setDu("");
              setAu("");
              void charger("", "");
            }}
          >
            Réinitialiser
          </button>
        </form>

        {loading && <p className="status-msg">Chargement de l’historique…</p>}
        {error && <div className="alert-danger">{error}</div>}

        {!loading && !error && data && (
          <>
            {pointsCourbe.length > 0 && (
              <div
                className="chart-container modal-chart"
                role="img"
                aria-label={`Historique de ${element.libelle || element.code}`}
              >
                <ResponsiveContainer width="100%" height={240}>
                  <LineChart data={pointsCourbe} margin={{ top: 8, right: 16, left: 0, bottom: 8 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
                    <XAxis dataKey="date" tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                    <YAxis tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                    <Tooltip
                      contentStyle={{
                        backgroundColor: "var(--color-surface)",
                        borderColor: "var(--color-border)",
                        color: "var(--color-text)",
                      }}
                    />
                    <Legend />
                    <Line
                      type="monotone"
                      dataKey="valeur"
                      name="Valeur"
                      stroke="var(--color-turquoise)"
                      strokeWidth={2}
                      dot={{ r: 3 }}
                    />
                  </LineChart>
                </ResponsiveContainer>
              </div>
            )}

            <div className="table-wrap modal-table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Collecté le</th>
                    <th>Données</th>
                  </tr>
                </thead>
                <tbody>
                  {data.points.length === 0 ? (
                    <tr>
                      <td colSpan={2}>Aucun point sur cette période.</td>
                    </tr>
                  ) : (
                    paginer(data.points, page, PAGE_SIZE_HIST).map((pt, idx) => (
                      <tr key={idx}>
                        <td>{new Date(pt.collecte_le).toLocaleString("fr-FR")}</td>
                        <td>
                          <code>{JSON.stringify(pt.donnees)}</code>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
              <Pagination
                totalItems={data.points.length}
                pageSize={PAGE_SIZE_HIST}
                currentPage={page}
                onPageChange={setPage}
                ariaLabel="Pagination de l'historique"
              />
            </div>
          </>
        )}
      </div>
    </div>
  );
}
