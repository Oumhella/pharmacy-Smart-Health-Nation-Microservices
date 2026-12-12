import { useCallback, useEffect, useMemo, useState } from "react";
import {
  ApiError,
  IS_DEMO_MODE,
  fetchIndicateurs,
  fetchSources,
  getQualityReports,
  getStats,
  getSupervisionHub,
  triggerCollecte,
} from "./api/client";
import brandLogo from "./assets/smart-health-nation-logo.png";
import { HistoriqueModal } from "./components/HistoriqueModal";
import { IndicateurCard } from "./components/IndicateurCard";
import { QualitePanel } from "./components/QualitePanel";
import { VolumesPanel } from "./components/VolumesPanel";
import {
  extraireDateHub,
  filtrerIndicateursHorsHub,
  filtrerSourcesHorsHub,
} from "./lib/hub";
import type { QualityReportItem, StatsResponse } from "./types/quality";
import type {
  ElementIndicateur,
  HubEnvelope,
  SourceEtat,
  SourceIndicateurs,
} from "./types/supervision";

const THEME_KEY = "shn-theme";
type Theme = "light" | "dark";
type PageId = "services" | "hub" | "qualite" | "volumes";

function getInitialTheme(): Theme {
  const saved = window.localStorage.getItem(THEME_KEY);
  if (saved === "light" || saved === "dark") return saved;
  return window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}

function formaterDate(iso: string | null | undefined): string {
  if (!iso) return "—";
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString("fr-FR");
}

function IconActivity() {
  return (
    <svg className="nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <polyline points="22 12 18 12 15 21 9 3 6 12 2 12" />
    </svg>
  );
}

function IconHub() {
  return (
    <svg className="nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="3" y="3" width="7" height="7" rx="1" />
      <rect x="14" y="3" width="7" height="7" rx="1" />
      <rect x="3" y="14" width="7" height="7" rx="1" />
      <rect x="14" y="14" width="7" height="7" rx="1" />
    </svg>
  );
}

function IconShieldCheck() {
  return (
    <svg className="nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" />
      <path d="m9 12 2 2 4-4" />
    </svg>
  );
}

function IconDatabase() {
  return (
    <svg className="nav-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <ellipse cx="12" cy="5" rx="9" ry="3" />
      <path d="M21 12c0 1.66-4 3-9 3s-9-1.34-9-3" />
      <path d="M3 5v14c0 1.66 4 3 9 3s9-1.34 9-3V5" />
    </svg>
  );
}

function IconRefresh({ spinning }: { spinning: boolean }) {
  return (
    <svg
      className={`btn-icon ${spinning ? "icon-spin" : ""}`}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" />
      <path d="M3 3v5h5" />
      <path d="M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16" />
      <path d="M16 16h5v5" />
    </svg>
  );
}

function IconMoon() {
  return (
    <svg className="btn-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
    </svg>
  );
}

function IconSun() {
  return (
    <svg className="btn-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <circle cx="12" cy="12" r="4" />
      <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41" />
    </svg>
  );
}

export default function App() {
  const [theme, setTheme] = useState<Theme>(getInitialTheme);
  const [activePage, setActivePage] = useState<PageId>("services");
  const [sources, setSources] = useState<SourceEtat[]>([]);
  const [indicateurs, setIndicateurs] = useState<SourceIndicateurs[]>([]);
  const [loading, setLoading] = useState(true);
  const [collecting, setCollecting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [infoMsg, setInfoMsg] = useState<string | null>(null);
  const [selectedSource, setSelectedSource] = useState<string | null>(null);
  const [qualityItems, setQualityItems] = useState<QualityReportItem[]>([]);
  const [qualityLoading, setQualityLoading] = useState(true);
  const [qualityError, setQualityError] = useState<string | null>(null);
  const [statsData, setStatsData] = useState<StatsResponse | null>(null);
  const [statsLoading, setStatsLoading] = useState(true);
  const [statsError, setStatsError] = useState<string | null>(null);
  const [hubData, setHubData] = useState<HubEnvelope | null>(null);
  const [hubLoading, setHubLoading] = useState(true);
  const [hubError, setHubError] = useState<string | null>(null);
  const [selection, setSelection] = useState<{
    source: string;
    element: ElementIndicateur;
  } | null>(null);

  useEffect(() => {
    document.documentElement.setAttribute("data-theme", theme);
    window.localStorage.setItem(THEME_KEY, theme);
  }, [theme]);

  const chargerDonnees = useCallback(async () => {
    setError(null);
    setQualityError(null);
    setStatsError(null);
    setHubError(null);

    const [supRes, hubRes, qualRes, statsRes] = await Promise.allSettled([
      Promise.all([fetchSources(), fetchIndicateurs()]),
      getSupervisionHub(),
      getQualityReports(),
      getStats(),
    ]);

    if (supRes.status === "fulfilled") {
      const [srcs, inds] = supRes.value;
      const srcsFiltrees = filtrerSourcesHorsHub(srcs);
      const indsFiltres = filtrerIndicateursHorsHub(inds);
      setSources(srcsFiltrees);
      setIndicateurs(indsFiltres);
      setSelectedSource((prev) => {
        if (prev === "__all__") return prev;
        if (prev && indsFiltres.some((g) => g.source === prev)) return prev;
        return indsFiltres[0]?.source ?? null;
      });
    } else {
      const err = supRes.reason;
      setError(
        err instanceof ApiError
          ? err.message
          : "Erreur inattendue lors du chargement des données.",
      );
    }
    setLoading(false);

    if (hubRes.status === "fulfilled") {
      setHubData(hubRes.value);
    } else {
      const err = hubRes.reason;
      setHubError(
        err instanceof ApiError
          ? err.message
          : "Erreur lors du chargement des indicateurs du Hub.",
      );
    }
    setHubLoading(false);

    if (qualRes.status === "fulfilled") {
      setQualityItems(qualRes.value);
    } else {
      const err = qualRes.reason;
      setQualityError(
        err instanceof ApiError
          ? err.message
          : "Erreur lors du chargement des rapports de qualité.",
      );
    }
    setQualityLoading(false);

    if (statsRes.status === "fulfilled") {
      setStatsData(statsRes.value);
    } else {
      const err = statsRes.reason;
      setStatsError(
        err instanceof ApiError
          ? err.message
          : "Erreur lors du chargement des volumes par région.",
      );
    }
    setStatsLoading(false);
  }, []);

  useEffect(() => {
    void chargerDonnees();
    const timer = window.setInterval(() => {
      void chargerDonnees();
    }, 60_000);
    return () => window.clearInterval(timer);
  }, [chargerDonnees]);

  const handleActualiser = async () => {
    setCollecting(true);
    setInfoMsg(null);
    setError(null);
    try {
      await triggerCollecte();
      setInfoMsg("Collecte terminée et données actualisées.");
      await chargerDonnees();
    } catch (err) {
      if (err instanceof ApiError && err.status === 409) {
        setInfoMsg("Une collecte est déjà en cours. Veuillez patienter quelques instants.");
      } else {
        setError(
          err instanceof ApiError
            ? err.message
            : "Échec du déclenchement de la collecte.",
        );
      }
    } finally {
      setCollecting(false);
    }
  };

  const nbSourcesKo = useMemo(
    () => sources.filter((s) => s.statut !== "joignable").length,
    [sources],
  );
  const nbAnomalies = useMemo(
    () => qualityItems.reduce((acc, item) => acc + (item.defects ?? 0), 0),
    [qualityItems],
  );

  const pageTitles: Record<PageId, { title: string; subtitle: string }> = {
    services: {
      title: "Activité des services",
      subtitle: "Disponibilité en temps réel et indicateurs collectés des microservices",
    },
    hub: {
      title: "Health Data Hub",
      subtitle: "Indicateurs analytiques agrégés de l’entrepôt OMOP",
    },
    qualite: {
      title: "Qualité des données",
      subtitle: "Contrôles de complétude, cohérence et codage OMOP par région",
    },
    volumes: {
      title: "Volumes par région",
      subtitle: "Répartition des données dans les schémas régionaux de l’entrepôt",
    },
  };

  const hubDate = extraireDateHub(hubData);

  return (
    <div className="dashboard-layout">
      <aside className="sidebar" aria-label="Navigation principale">
        <div className="sidebar-brand">
          <img
            src={brandLogo}
            alt="Logo Smart Health Nation – Maroc 2030"
            className="brand-logo"
          />
          <div className="sidebar-brand-text">
            <span className="sidebar-app-name">Supervision</span>
            <span className="sidebar-app-sub">Health Data Hub</span>
          </div>
        </div>

        <nav className="sidebar-nav" role="tablist" aria-label="Pages de supervision">
          <button
            type="button"
            role="tab"
            aria-selected={activePage === "services"}
            className={`sidebar-link ${activePage === "services" ? "sidebar-link-active" : ""}`}
            onClick={() => setActivePage("services")}
          >
            <IconActivity />
            <span className="sidebar-link-label">Activité des services</span>
            {nbSourcesKo > 0 && (
              <span className="nav-pill nav-pill-danger" title="Sources indisponibles">
                {nbSourcesKo}
              </span>
            )}
          </button>

          <button
            type="button"
            role="tab"
            aria-selected={activePage === "hub"}
            className={`sidebar-link ${activePage === "hub" ? "sidebar-link-active" : ""}`}
            onClick={() => setActivePage("hub")}
          >
            <IconHub />
            <span className="sidebar-link-label">Health Data Hub</span>
          </button>

          <button
            type="button"
            role="tab"
            aria-selected={activePage === "qualite"}
            className={`sidebar-link ${activePage === "qualite" ? "sidebar-link-active" : ""}`}
            onClick={() => setActivePage("qualite")}
          >
            <IconShieldCheck />
            <span className="sidebar-link-label">Qualité des données</span>
            {nbAnomalies > 0 && (
              <span className="nav-pill nav-pill-neutral" title="Anomalies détectées">
                {nbAnomalies}
              </span>
            )}
          </button>

          <button
            type="button"
            role="tab"
            aria-selected={activePage === "volumes"}
            className={`sidebar-link ${activePage === "volumes" ? "sidebar-link-active" : ""}`}
            onClick={() => setActivePage("volumes")}
          >
            <IconDatabase />
            <span className="sidebar-link-label">Volumes par région</span>
          </button>
        </nav>

        <div className="sidebar-footer">
          <span className="sidebar-hint">Rafraîchissement auto · 60 s</span>
        </div>
      </aside>

      <div className="workspace">
        <header className="top-bar">
          <div className="top-bar-inner">
            <div>
              <h1 className="page-title">{pageTitles[activePage].title}</h1>
              <p className="page-subtitle">{pageTitles[activePage].subtitle}</p>
            </div>

            <div className="header-actions">
              <button
                type="button"
                className="btn btn-primary btn-icon-only"
                onClick={() => void handleActualiser()}
                disabled={collecting}
                aria-label="Actualiser les données et lancer une collecte"
                title={collecting ? "Collecte en cours…" : "Actualiser"}
              >
                <IconRefresh spinning={collecting} />
              </button>
              <button
                type="button"
                className="btn btn-icon-only"
                onClick={() => setTheme((t) => (t === "light" ? "dark" : "light"))}
                aria-label={
                  theme === "light" ? "Activer le thème sombre" : "Activer le thème clair"
                }
                title={theme === "light" ? "Thème sombre" : "Thème clair"}
              >
                {theme === "light" ? <IconMoon /> : <IconSun />}
              </button>
            </div>
          </div>
        </header>

        <main className="main-content">
          {IS_DEMO_MODE && (
            <div className="alert-demo" role="status">
              Mode démonstration : données fictives
            </div>
          )}
          {infoMsg && (
            <div className="alert-info" role="status">
              {infoMsg}
            </div>
          )}

          {activePage === "services" && (
            <>
              {error && (
                <div className="alert-danger" role="alert">
                  {error}
                </div>
              )}

              <section className="section-block" aria-labelledby="titre-sources">
                <h2 id="titre-sources" className="section-title">
                  État des sources
                </h2>
                {loading ? (
                  <p className="status-msg">Chargement des sources…</p>
                ) : sources.length === 0 ? (
                  <p className="status-msg">Aucune source collectée pour le moment.</p>
                ) : (
                  <div className="sources-grid">
                    {sources.map((src) => {
                      const ok = src.statut === "joignable";
                      return (
                        <article
                          key={src.source}
                          className={`source-card source-card-clickable ${
                            selectedSource === src.source ? "source-card-active" : ""
                          }`}
                          onClick={() => setSelectedSource(src.source)}
                          onKeyDown={(e) => {
                            if (e.key === "Enter" || e.key === " ") {
                              e.preventDefault();
                              setSelectedSource(src.source);
                            }
                          }}
                          tabIndex={0}
                          role="button"
                          aria-label={`Afficher les indicateurs de ${src.source}`}
                        >
                          <div className="source-card-head">
                            <h3 className="source-name">{src.source}</h3>
                            <span
                              className={`badge ${ok ? "badge-ok" : "badge-ko"}`}
                              aria-label={`Statut de ${src.source} : ${src.statut}`}
                            >
                              {src.statut}
                            </span>
                          </div>
                          <p className="source-meta">
                            Dernière collecte : {formaterDate(src.derniere_collecte)}
                          </p>
                          {src.nb_elements !== null && (
                            <p className="source-meta">Éléments : {src.nb_elements}</p>
                          )}
                          {!ok && src.derniere_erreur && (
                            <p className="source-error">
                              Erreur ({formaterDate(src.derniere_erreur.date)}) :{" "}
                              {src.derniere_erreur.erreur}
                            </p>
                          )}
                        </article>
                      );
                    })}
                  </div>
                )}
              </section>

              <section className="section-block" aria-labelledby="titre-indicateurs">
                <h2 id="titre-indicateurs" className="section-title">
                  Indicateurs
                </h2>
                {loading ? (
                  <p className="status-msg">Chargement des indicateurs…</p>
                ) : indicateurs.length === 0 ? (
                  <p className="status-msg">Aucun indicateur disponible.</p>
                ) : (
                  <>
                    <nav className="source-tabs" role="tablist" aria-label="Microservices">
                      {indicateurs.map((grp) => {
                        const active = selectedSource === grp.source;
                        const ok = grp.statut === "joignable";
                        return (
                          <button
                            key={grp.source}
                            type="button"
                            role="tab"
                            aria-selected={active}
                            className={`source-tab ${active ? "source-tab-active" : ""}`}
                            onClick={() => setSelectedSource(grp.source)}
                          >
                            <span
                              className={`tab-dot ${ok ? "tab-dot-ok" : "tab-dot-ko"}`}
                              aria-hidden="true"
                            />
                            <span>{grp.source}</span>
                            <span className="tab-count">{grp.elements.length}</span>
                          </button>
                        );
                      })}
                      <button
                        type="button"
                        role="tab"
                        aria-selected={selectedSource === "__all__"}
                        className={`source-tab ${selectedSource === "__all__" ? "source-tab-active" : ""}`}
                        onClick={() => setSelectedSource("__all__")}
                      >
                        <span>Toutes</span>
                      </button>
                    </nav>

                    {(selectedSource === "__all__"
                      ? indicateurs
                      : indicateurs.filter((grp) => grp.source === selectedSource)
                    ).map((grp) => (
                      <div key={grp.source} className="source-section">
                        <div className="source-section-head">
                          <h3>{grp.source}</h3>
                          {grp.statut === "indisponible" && (
                            <span
                              className="badge badge-ko"
                              aria-label={`Avertissement : donnée du ${formaterDate(grp.collecte_le)}`}
                            >
                              donnée du {formaterDate(grp.collecte_le)}
                            </span>
                          )}
                        </div>
                        <div className="indicators-grid">
                          {grp.elements.map((el) => (
                            <IndicateurCard
                              key={`${grp.source}-${el.code}`}
                              source={grp.source}
                              element={el}
                              onSelect={(s, e) => setSelection({ source: s, element: e })}
                            />
                          ))}
                        </div>
                      </div>
                    ))}
                  </>
                )}
              </section>
            </>
          )}

          {activePage === "hub" && (
            <section className="section-block" aria-labelledby="titre-hub">
              <div className="panel-head">
                <h2 id="titre-hub" className="section-title">
                  Indicateurs du Health Data Hub
                </h2>
                {hubDate && (
                  <span className="hub-meta-date">
                    Généré le : {formaterDate(hubDate)}
                  </span>
                )}
              </div>

              {hubLoading && <p className="status-msg">Chargement des indicateurs du Hub…</p>}
              {hubError && (
                <div className="alert-danger" role="alert">
                  {hubError}
                </div>
              )}
              {!hubLoading && !hubError && (!hubData || hubData.elements.length === 0) && (
                <p className="status-msg">Aucun indicateur du Hub disponible.</p>
              )}
              {!hubLoading && !hubError && hubData && hubData.elements.length > 0 && (
                <div className="indicators-grid">
                  {hubData.elements.map((el) => (
                    <IndicateurCard
                      key={`hub-${el.code}`}
                      source={hubData.source}
                      element={el}
                    />
                  ))}
                </div>
              )}
            </section>
          )}

          {activePage === "qualite" && (
            <QualitePanel
              items={qualityItems}
              loading={qualityLoading}
              error={qualityError}
              hideTitle
            />
          )}

          {activePage === "volumes" && (
            <VolumesPanel
              stats={statsData}
              loading={statsLoading}
              error={statsError}
            />
          )}
        </main>
      </div>

      {selection && (
        <HistoriqueModal
          source={selection.source}
          element={selection.element}
          onClose={() => setSelection(null)}
        />
      )}
    </div>
  );
}
