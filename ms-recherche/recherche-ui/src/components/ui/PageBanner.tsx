import type { ReactNode } from "react";

interface PageBannerProps {
  surtitre?: string;
  titre: string;
  description?: ReactNode;
  actions?: ReactNode;
}

/** Bandeau de page : fond sable et motif hexagonal, comme la page de choix des espaces. */
export default function PageBanner({ surtitre, titre, description, actions }: PageBannerProps) {
  return (
    <section className="page-banner" aria-labelledby="page-title">
      <div className="welcome-pattern" aria-hidden="true">
        <svg viewBox="0 0 840 720" preserveAspectRatio="xMidYMid slice">
          <defs>
            <pattern id="banner-hexagons" width="84" height="72" patternUnits="userSpaceOnUse">
              <path d="M21 2 38 11V29L21 38 4 29V11Z M63 38 80 47V65L63 74 46 65V47Z" />
            </pattern>
          </defs>
          <rect width="100%" height="100%" fill="url(#banner-hexagons)" />
        </svg>
      </div>
      <div className="page-banner-content">
        <div>
          {surtitre && <span className="section-eyebrow">{surtitre}</span>}
          <h1 id="page-title">{titre}</h1>
          {description && <p className="page-banner-description">{description}</p>}
        </div>
        {actions && <div className="page-banner-actions">{actions}</div>}
      </div>
    </section>
  );
}
