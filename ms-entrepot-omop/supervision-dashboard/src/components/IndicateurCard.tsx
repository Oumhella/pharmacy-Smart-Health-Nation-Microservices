import { useState } from "react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import {
  normaliserBarres,
  normaliserCourbe,
  normaliserKpi,
  normaliserRepli,
  normaliserTableau,
  normaliserTexte,
  type PeriodeObjet,
} from "../lib/normalizers";
import type { ElementIndicateur } from "../types/supervision";
import { Pagination, paginer } from "./Pagination";

const COULEURS_SERIES = [
  "var(--color-blue)",
  "var(--color-turquoise)",
  "var(--color-danger)",
  "var(--color-slate)",
];

function formaterPeriode(periode: string | PeriodeObjet | null): string | null {
  if (!periode) return null;
  if (typeof periode === "string") return periode;
  const debut = periode.debut_inclus ? periode.debut_inclus.slice(0, 10) : "";
  const fin = periode.fin_exclue ? periode.fin_exclue.slice(0, 10) : "";
  return debut && fin ? `${debut} → ${fin}` : debut || fin || null;
}

interface IndicateurCardProps {
  source: string;
  element: ElementIndicateur;
  onSelect?: (source: string, element: ElementIndicateur) => void;
}

const PAGE_SIZE_TABLE_CARD = 5;

export function IndicateurCard({ source, element, onSelect }: IndicateurCardProps) {
  const [tablePage, setTablePage] = useState(1);
  const titre = element.libelle || element.code;
  const aff = element.affichage?.toLowerCase();

  const renderContenu = () => {
    if (aff === "kpi") {
      const kpi = normaliserKpi(element.donnees);
      if (kpi) {
        const periodeTxt = formaterPeriode(kpi.periode);
        return (
          <div className="kpi-block">
            <div className="kpi-main">
              <span className="kpi-value">{kpi.valeur}</span>
              {kpi.unite && <span className="kpi-unit">{kpi.unite}</span>}
            </div>
            <div className="kpi-meta">
              {kpi.numerateur !== null && kpi.denominateur !== null && (
                <span>
                  Ratio : {kpi.numerateur} / {kpi.denominateur}
                </span>
              )}
              {kpi.effectif !== null && <span>Effectif : {kpi.effectif}</span>}
              {periodeTxt && <span>Période : {periodeTxt}</span>}
              {kpi.date && <span>Date : {kpi.date}</span>}
            </div>
          </div>
        );
      }
    }

    if (aff === "barres") {
      const barres = normaliserBarres(element.donnees);
      if (barres) {
        const periodeTxt = formaterPeriode(barres.periode);
        return (
          <div className="chart-block">
            {(barres.unite || periodeTxt) && (
              <div className="chart-meta">
                {barres.unite && <span>Unité : {barres.unite}</span>}
                {periodeTxt && <span>Période : {periodeTxt}</span>}
              </div>
            )}
            <div className="chart-container" role="img" aria-label={`Graphique en barres : ${titre}`}>
              <ResponsiveContainer width="100%" height={220}>
                <BarChart data={barres.items} margin={{ top: 8, right: 12, left: 0, bottom: 8 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
                  <XAxis dataKey="categorie" tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                  <YAxis tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: "var(--color-surface)",
                      borderColor: "var(--color-border)",
                      color: "var(--color-text)",
                    }}
                  />
                  <Bar dataKey="valeur" fill="var(--color-blue)" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        );
      }
    }

    if (aff === "courbe") {
      const courbe = normaliserCourbe(element.donnees);
      if (courbe) {
        const periodeTxt = formaterPeriode(courbe.periode);
        return (
          <div className="chart-block">
            {(courbe.unite || periodeTxt) && (
              <div className="chart-meta">
                {courbe.unite && <span>Unité : {courbe.unite}</span>}
                {periodeTxt && <span>Période : {periodeTxt}</span>}
              </div>
            )}
            <div className="chart-container" role="img" aria-label={`Graphique en courbe : ${titre}`}>
              <ResponsiveContainer width="100%" height={300}>
                <LineChart data={courbe.points} margin={{ top: 8, right: 12, left: 0, bottom: 8 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
                  <XAxis dataKey="label" tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                  <YAxis tick={{ fill: "var(--color-text-secondary)", fontSize: 11 }} />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: "var(--color-surface)",
                      borderColor: "var(--color-border)",
                      color: "var(--color-text)",
                    }}
                  />
                  <Legend />
                  {courbe.series.map((serie, idx) => (
                    <Line
                      key={serie}
                      type="monotone"
                      dataKey={serie}
                      stroke={COULEURS_SERIES[idx % COULEURS_SERIES.length]}
                      strokeWidth={2}
                      dot={{ r: 3 }}
                    />
                  ))}
                </LineChart>
              </ResponsiveContainer>
            </div>
          </div>
        );
      }
    }

    if (aff === "tableau") {
      if (tabNormalise) {
        const lignesPage = paginer(tabNormalise.lignes, tablePage, PAGE_SIZE_TABLE_CARD);
        return (
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  {tabNormalise.colonnes.map((col) => (
                    <th key={col}>{col}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {lignesPage.map((ligne, i) => (
                  <tr key={i}>
                    {ligne.map((cell, j) => (
                      <td key={j}>{cell}</td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination
              totalItems={tabNormalise.lignes.length}
              pageSize={PAGE_SIZE_TABLE_CARD}
              currentPage={tablePage}
              onPageChange={setTablePage}
              ariaLabel={`Pagination de ${titre}`}
            />
          </div>
        );
      }
    }

    if (aff === "texte") {
      const txt = normaliserTexte(element.donnees);
      if (txt) {
        return <p className="texte-block">{txt.texte}</p>;
      }
    }

    const repli = normaliserRepli(element.donnees);
    if (repli.kind === "kv") {
      return (
        <div className="table-wrap">
          <table className="data-table">
            <tbody>
              {repli.entries.map((entry) => (
                <tr key={entry.cle}>
                  <th>{entry.cle}</th>
                  <td>{entry.valeur}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      );
    }

    return <pre className="json-fallback">{repli.json}</pre>;
  };

  const cliquable = typeof onSelect === "function";
  const tabNormalise = aff === "tableau" ? normaliserTableau(element.donnees) : null;
  const estLarge =
    aff === "courbe" || (tabNormalise !== null && tabNormalise.colonnes.length >= 5);

  return (
    <article
      className={`indicator-card ${cliquable ? "" : "indicator-card-static"} ${
        estLarge ? "indicator-card-wide" : ""
      }`}
      onClick={cliquable ? () => onSelect(source, element) : undefined}
      onKeyDown={
        cliquable
          ? (e) => {
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                onSelect(source, element);
              }
            }
          : undefined
      }
      tabIndex={cliquable ? 0 : undefined}
      role={cliquable ? "button" : undefined}
      aria-label={cliquable ? `Voir l'historique de ${titre} (${source})` : undefined}
    >
      <header className="indicator-header">
        <h3 className="indicator-title">{titre}</h3>
        <span className="indicator-code">{element.code}</span>
      </header>
      <div className="indicator-body">{renderContenu()}</div>
      {cliquable && (
        <footer className="indicator-footer">
          <span>Cliquer pour voir l’historique</span>
        </footer>
      )}
    </article>
  );
}
