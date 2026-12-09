// Espace Chercheur — liste « Mes projets » (Personne 1).
import { Link, useSearchParams } from "react-router-dom";
import { listerMesProjets } from "../../api/projets";
import PageBanner from "../../components/ui/PageBanner";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice, Vide } from "../../components/ui/Etats";
import { formaterDate } from "../../components/ui/format";
import { useApi } from "../../hooks/useApi";
import type { PageResponse, ProjetResume, StatutProjet } from "../../types/projet";

const STATUTS_VALIDES: StatutProjet[] = ["SOUMIS", "EN_EVALUATION", "ACCEPTE", "REFUSE"];

const FILTRES: { label: string; statut: StatutProjet | null }[] = [
  { label: "Tous", statut: null },
  { label: "Soumis", statut: "SOUMIS" },
  { label: "En évaluation", statut: "EN_EVALUATION" },
  { label: "Acceptés", statut: "ACCEPTE" },
  { label: "Refusés", statut: "REFUSE" },
];

const TAILLE_PAGE = 5;

function lireFiltre(brut: string | null): StatutProjet | null {
  return brut && STATUTS_VALIDES.includes(brut as StatutProjet) ? (brut as StatutProjet) : null;
}

function lirePage(brut: string | null): number {
  const page = Number(brut);
  return Number.isInteger(page) && page > 0 ? page : 1;
}

export default function SuiviProjetsPage() {
  const [params, setParams] = useSearchParams();
  const statut = lireFiltre(params.get("statut"));
  const page = lirePage(params.get("page"));
  // Filtre et pagination sont appliqués par le serveur (JWT) ; on recharge à chaque changement.
  const { etat, recharger } = useApi(() => listerMesProjets(statut, page, TAILLE_PAGE), [statut, page]);

  function choisirFiltre(nouveau: StatutProjet | null) {
    const suivants = new URLSearchParams();
    if (nouveau) suivants.set("statut", nouveau);
    setParams(suivants);
  }

  function changerPage(nouvelle: number) {
    const suivants = new URLSearchParams(params);
    if (nouvelle <= 1) suivants.delete("page");
    else suivants.set("page", String(nouvelle));
    setParams(suivants);
  }

  return (
    <>
      <PageBanner
        surtitre="Espace Chercheur"
        titre="Mes projets"
        description="Vos projets de recherche, du plus récent au plus ancien. Ouvrez un projet pour consulter son périmètre et la décision du comité."
      />

      <div className="page-section">
        <div className="card list-card">
          <div className="list-toolbar">
            <div className="filter-chips" role="group" aria-label="Filtrer par statut">
              {FILTRES.map((filtre) => (
                <button
                  key={filtre.label}
                  type="button"
                  className="filter-chip"
                  aria-pressed={filtre.statut === statut}
                  onClick={() => choisirFiltre(filtre.statut)}
                >
                  {filtre.label}
                </button>
              ))}
            </div>
          </div>

          {etat.statut === "chargement" && <Chargement message="Chargement de vos projets…" />}

          {etat.statut === "erreur" && <ErreurNotice erreur={etat.erreur} onReessayer={recharger} />}

          {etat.statut === "ok" && (
            <TableauProjets resultat={etat.donnees} statutFiltre={statut} onChangerPage={changerPage} />
          )}
        </div>
      </div>
    </>
  );
}

interface TableauProjetsProps {
  resultat: PageResponse<ProjetResume>;
  statutFiltre: StatutProjet | null;
  onChangerPage: (page: number) => void;
}

function TableauProjets({ resultat, statutFiltre, onChangerPage }: TableauProjetsProps) {
  if (resultat.total === 0) {
    if (statutFiltre) {
      return (
        <Vide titre="Aucun projet">
          Aucun projet ne correspond à ce statut.
        </Vide>
      );
    }
    return (
      <Vide titre="Aucun projet">
        <span>Vous n’avez encore déposé aucun projet de recherche.</span>
        <Link className="btn btn-primary notice-action" to="/chercheur/projets/nouveau">
          Déposer un projet
        </Link>
      </Vide>
    );
  }

  return (
    <>
      <p className="list-count" role="status">
        {resultat.total} projet{resultat.total > 1 ? "s" : ""}
        {statutFiltre ? " au total" : ""}
      </p>
      <div className="table-wrapper">
        <table className="data-table">
          <caption className="sr-only">Mes projets de recherche</caption>
          <thead>
            <tr>
              <th scope="col">Projet</th>
              <th scope="col">Dépôt</th>
              <th scope="col">Statut</th>
              <th scope="col">
                <span className="sr-only">Action</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {resultat.contenu.map((projet) => (
              <tr key={projet.id}>
                <td>
                  <Link className="table-link" to={`/chercheur/projets/${projet.id}`}>
                    {projet.titre}
                  </Link>
                  <span className="table-sub">Projet n° {projet.id}</span>
                </td>
                <td>
                  <time dateTime={projet.dateSoumission}>{formaterDate(projet.dateSoumission)}</time>
                </td>
                <td>
                  <StatutBadge statut={projet.statut} />
                </td>
                <td className="table-action">
                  <Link
                    className="btn btn-secondary btn-sm"
                    to={`/chercheur/projets/${projet.id}`}
                    aria-label={`Consulter : ${projet.titre}`}
                  >
                    Consulter
                  </Link>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {resultat.totalPages > 1 && (
        <nav className="pagination" aria-label="Pagination des projets">
          <span className="pagination-info">
            Page {resultat.page} sur {resultat.totalPages}
          </span>
          <div className="pagination-controls">
            <button
              className="btn btn-secondary btn-sm"
              type="button"
              disabled={resultat.page <= 1}
              onClick={() => onChangerPage(resultat.page - 1)}
            >
              Précédent
            </button>
            <button
              className="btn btn-secondary btn-sm"
              type="button"
              disabled={resultat.page >= resultat.totalPages}
              onClick={() => onChangerPage(resultat.page + 1)}
            >
              Suivant
            </button>
          </div>
        </nav>
      )}
    </>
  );
}
