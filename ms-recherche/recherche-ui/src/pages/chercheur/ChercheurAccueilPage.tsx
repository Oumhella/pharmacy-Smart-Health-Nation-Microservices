// Espace Chercheur — accueil (Personne 1).
import { Link } from "react-router-dom";
import { statistiquesProjets } from "../../api/projets";
import PageBanner from "../../components/ui/PageBanner";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice, Vide } from "../../components/ui/Etats";
import { formaterDate } from "../../components/ui/format";
import { useApi } from "../../hooks/useApi";
import type { ProjetResume, StatistiquesProjet, StatutProjet } from "../../types/projet";

const INDICATEURS: { statut: StatutProjet; label: string; accent: string }[] = [
  { statut: "SOUMIS", label: "Soumis", accent: "blue" },
  { statut: "EN_EVALUATION", label: "En évaluation", accent: "slate" },
  { statut: "ACCEPTE", label: "Accepté", accent: "turquoise" },
  { statut: "REFUSE", label: "Refusé", accent: "danger" },
];

export default function ChercheurAccueilPage() {
  const { etat, recharger } = useApi(() => statistiquesProjets(), []);

  return (
    <>
      <PageBanner
        surtitre="Espace Chercheur"
        titre="Mes projets de recherche"
        description="Déposez vos projets sur les données de santé et suivez leur évaluation par le comité. Le périmètre est décrit de façon structurée pour garantir une analyse reproductible."
        actions={
          <>
            <Link className="btn btn-primary" to="/chercheur/projets/nouveau">
              Déposer un projet
            </Link>
            <Link className="btn btn-secondary" to="/chercheur/projets">
              Mes projets
            </Link>
          </>
        }
      />

      <div className="page-section">
        {etat.statut === "chargement" && <Chargement message="Chargement de vos projets…" />}

        {etat.statut === "erreur" && <ErreurNotice erreur={etat.erreur} onReessayer={recharger} />}

        {etat.statut === "ok" && <Tableau stats={etat.donnees} />}
      </div>
    </>
  );
}

function Tableau({ stats }: { stats: StatistiquesProjet }) {
  const total = Object.values(stats.parStatut).reduce((somme, nombre) => somme + nombre, 0);

  if (total === 0) {
    return (
      <Vide titre="Aucun projet pour l’instant">
        <span>Vous n’avez encore déposé aucun projet de recherche.</span>
        <Link className="btn btn-primary notice-action" to="/chercheur/projets/nouveau">
          Déposer mon premier projet
        </Link>
      </Vide>
    );
  }

  const nombre = new Intl.NumberFormat("fr-MA");

  return (
    <>
      <p className="list-count" role="status">
        {nombre.format(total)} projet{total > 1 ? "s" : ""} au total
      </p>

      <ul className="stats-grid" aria-label="Mes projets par statut">
        {INDICATEURS.map(({ statut, label, accent }) => (
          <li key={statut}>
            <Link className={`stat-card stat-${accent}`} to={`/chercheur/projets?statut=${statut}`}>
              <strong className="stat-value">{nombre.format(stats.parStatut[statut] ?? 0)}</strong>
              <span className="stat-label">{label}</span>
            </Link>
          </li>
        ))}
      </ul>

      <Derniers recents={stats.recents} />
    </>
  );
}

function Derniers({ recents }: { recents: ProjetResume[] }) {
  return (
    <section className="home-section" aria-labelledby="derniers-heading">
      <div className="section-heading">
        <span className="heading-icon" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none">
            <path d="M4 7h16M4 12h16M4 17h10" />
          </svg>
        </span>
        <div>
          <span className="section-eyebrow">Activité récente</span>
          <h2 id="derniers-heading">Derniers projets déposés</h2>
          <p>Vos dépôts les plus récents, à ouvrir pour consulter le détail.</p>
        </div>
        <Link className="btn btn-secondary heading-action" to="/chercheur/projets">
          Tout voir
        </Link>
      </div>

      <ul className="pending-list">
        {recents.map((projet) => (
          <li key={projet.id}>
            <Link className="pending-item" to={`/chercheur/projets/${projet.id}`}>
              <span className="pending-top">
                <StatutBadge statut={projet.statut} />
                <time className="pending-date" dateTime={projet.dateSoumission}>
                  {formaterDate(projet.dateSoumission)}
                </time>
              </span>
              <strong className="pending-title">{projet.titre}</strong>
              <span className="pending-action">
                Voir le détail <span aria-hidden="true">→</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
