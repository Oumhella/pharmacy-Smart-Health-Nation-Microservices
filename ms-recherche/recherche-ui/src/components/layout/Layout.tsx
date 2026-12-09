import { type ReactNode } from "react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { MODE_DEMO } from "../../api/client";
import { getUtilisateur } from "../../auth/token";
import brandLogo from "../../assets/smart-health-nation-logo.png";
import { useTheme } from "../../hooks/useTheme";

type NavigationIconName = "home" | "plus" | "folder" | "chart" | "download" | "search" | "user" | "inbox";
type NavigationLink = {
  to: string;
  label: string;
  icon: NavigationIconName;
  end?: boolean;
};

const CASTING_URL = import.meta.env.VITE_CASTING_URL || "/";

const navigationIcons: Record<NavigationIconName, ReactNode> = {
  home: (
    <>
      <path d="m3 10 9-7 9 7" />
      <path d="M5 9v12h14V9m-10 12v-7h6v7" />
    </>
  ),
  plus: (
    <>
      <rect x="4" y="4" width="16" height="16" rx="2" />
      <path d="M12 8v8m-4-4h8" />
    </>
  ),
  folder: (
    <>
      <path d="M3 7a2 2 0 0 1 2-2h5l2 2h7a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z" />
      <path d="M3 10h18" />
    </>
  ),
  chart: (
    <>
      <path d="M4 19V5m0 14h17" />
      <path d="m7 15 4-4 3 2 5-6" />
    </>
  ),
  download: (
    <>
      <path d="M12 3v12m-5-5 5 5 5-5" />
      <path d="M5 16v4h14v-4" />
    </>
  ),
  search: (
    <>
      <circle cx="10.8" cy="10.8" r="6.8" />
      <path d="m16 16 4.5 4.5" />
    </>
  ),
  user: (
    <>
      <circle cx="12" cy="8" r="4" />
      <path d="M4 20c0-4 3.6-7 8-7s8 3 8 7" />
    </>
  ),
  inbox: (
    <>
      <path d="M4 4h16l2 10v5H2v-5Z" />
      <path d="M2 14h6l2 3h4l2-3h6" />
    </>
  ),
};

const chercheurLinks: NavigationLink[] = [
  { to: "/chercheur", label: "Accueil", icon: "home", end: true },
  { to: "/chercheur/projets/nouveau", label: "Déposer un projet", icon: "plus" },
  { to: "/chercheur/projets", label: "Mes projets", icon: "folder", end: true },
  { to: "/chercheur/cohortes", label: "Cohortes", icon: "chart" },
  { to: "/chercheur/extraction", label: "Extraction", icon: "download" },
  { to: "/chercheur/registres", label: "Registres", icon: "search" },
  { to: "/chercheur/profil", label: "Mon profil", icon: "user" },
];

const comiteLinks: NavigationLink[] = [
  { to: "/comite", label: "Accueil", icon: "home", end: true },
  { to: "/comite/demandes", label: "Demandes", icon: "inbox" },
];

function NavigationIcon({ name }: { name: NavigationIconName }) {
  return (
    <svg className="nav-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      {navigationIcons[name]}
    </svg>
  );
}

function initiales(nom: string | null, email: string | null): string {
  if (nom) {
    return nom
      .replace(/^(dr\.?|pr\.?)\s+/i, "")
      .split(/\s+/)
      .slice(0, 2)
      .map((partie) => partie.charAt(0))
      .join("")
      .toUpperCase();
  }
  return email?.charAt(0).toUpperCase() ?? "U";
}

export default function Layout() {
  const isComite = useLocation().pathname.startsWith("/comite");
  const links = isComite ? comiteLinks : chercheurLinks;
  const { theme, basculer } = useTheme();
  const { nom, email } = getUtilisateur();
  const affichage = nom ?? email ?? "Utilisateur connecté";

  return (
    <div className="layout">
      <header className="app-topbar">
        <NavLink
          className="brand-link"
          to={isComite ? "/comite" : "/chercheur"}
          aria-label="Health Data Hub — accueil de l’espace"
        >
          <img className="brand-logo" src={brandLogo} alt="Maroc Smart Health Nation" />
          <span className="brand-copy">Plateforme hospitalière nationale · Maroc 2030</span>
        </NavLink>
        <div className="topbar-actions">
          {MODE_DEMO && (
            <span className="demo-badge" title="Données simulées, sans backend">
              Mode démo
            </span>
          )}
          <span className="workspace-badge">
            <span className="workspace-dot" aria-hidden="true" />
            {isComite ? "Espace Comité" : "Espace Chercheur"}
          </span>
          <a className="header-link" href={CASTING_URL} title="Retour au choix des espaces">
            <span>Changer d’espace</span>
          </a>
          <button
            className="theme-toggle"
            type="button"
            aria-label={`Passer au thème ${theme === "light" ? "sombre" : "clair"}`}
            title={`Thème ${theme === "light" ? "sombre" : "clair"}`}
            onClick={basculer}
          >
            {theme === "light" ? (
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path d="M20.2 15.1A8.3 8.3 0 0 1 8.9 3.8 8.5 8.5 0 1 0 20.2 15.1Z" />
              </svg>
            ) : (
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <circle cx="12" cy="12" r="4" />
                <path d="M12 2v2m0 16v2M4.93 4.93l1.42 1.42m11.3 11.3 1.42 1.42M2 12h2m16 0h2M4.93 19.07l1.42-1.42m11.3-11.3 1.42-1.42" />
              </svg>
            )}
          </button>
          <div className="profile-trigger" aria-label={`Connecté : ${affichage}`}>
            <span className="profile-avatar" aria-hidden="true">{initiales(nom, email)}</span>
            <span className="profile-copy">
              <span className="profile-name">{affichage}</span>
              <span className="profile-caption">{isComite ? "Espace Comité" : "Espace Chercheur"}</span>
            </span>
          </div>
        </div>
      </header>

      <div className={`workspace${isComite ? " workspace--comite" : ""}`}>
        <aside className="sidebar">
          <div className="sidebar-heading">
            {!isComite && <span className="sidebar-eyebrow">Navigation</span>}
            <h1>{isComite ? "Espace Comité de recherche" : "Espace Chercheur"}</h1>
          </div>
          <nav aria-label={`Navigation ${isComite ? "Comité" : "Chercheur"}`}>
            {links.map((link) => (
              <NavLink key={link.to} to={link.to} end={link.end}>
                {!isComite && <NavigationIcon name={link.icon} />}
                <span>{link.label}</span>
              </NavLink>
            ))}
          </nav>
          <div className="sidebar-footer">
            Health Data Hub <span>·</span> Maroc
          </div>
        </aside>
        <main className="content">
          <div className="content-inner">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  );
}
