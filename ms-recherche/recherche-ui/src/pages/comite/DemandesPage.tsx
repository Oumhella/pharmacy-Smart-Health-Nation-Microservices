// Espace Comité — liste des demandes (Personne 2).
import { useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { listerDemandes } from "../../api/comite";
import PageBanner from "../../components/ui/PageBanner";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice, Vide } from "../../components/ui/Etats";
import { formaterDate } from "../../components/ui/format";
import { useApi } from "../../hooks/useApi";
import type { StatutProjet } from "../../types/projet";
import type { DemandeResume } from "../../types/comite";

const STATUTS_VALIDES: StatutProjet[] = ["SOUMIS", "EN_EVALUATION", "ACCEPTE", "REFUSE"];
const A_EXAMINER: StatutProjet[] = ["SOUMIS", "EN_EVALUATION"];

/** Filtres proposés ; chacun correspond à une liste de statuts de l'API (vide = toutes). */
const FILTRES: { label: string; statuts: StatutProjet[] }[] = [
  { label: "Toutes", statuts: [] },
  { label: "À examiner", statuts: A_EXAMINER },
  { label: "Soumises", statuts: ["SOUMIS"] },
  { label: "En évaluation", statuts: ["EN_EVALUATION"] },
  { label: "Acceptées", statuts: ["ACCEPTE"] },
  { label: "Refusées", statuts: ["REFUSE"] },
];

/** Statuts de l'URL, sans doublon ni valeur inconnue, dans un ordre stable. */
function lireStatuts(params: URLSearchParams): StatutProjet[] {
  const demandes = new Set(params.getAll("statut"));
  return STATUTS_VALIDES.filter((statut) => demandes.has(statut));
}

function memesStatuts(a: StatutProjet[], b: StatutProjet[]): boolean {
  return a.length === b.length && a.every((statut) => b.includes(statut));
}

function normaliser(texte: string): string {
  return texte.normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
}

export default function DemandesPage() {
  const [params, setParams] = useSearchParams();
  const statuts = lireStatuts(params);
  const cle = statuts.join(",");
  const [recherche, setRecherche] = useState("");

  const { etat, recharger } = useApi(() => listerDemandes(statuts), [cle]);

  function choisirFiltre(nouveaux: StatutProjet[]) {
    const suivants = new URLSearchParams();
    nouveaux.forEach((statut) => suivants.append("statut", statut));
    setParams(suivants);
  }

  const filtreActif = FILTRES.find((filtre) => memesStatuts(filtre.statuts, statuts));

  return (
    <>
      <PageBanner
        surtitre="Espace Comité de recherche"
        titre="Demandes de projets"
        description="Projets déposés par les chercheurs, des plus anciens aux plus récents. Ouvrez une demande pour l’évaluer."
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
                  aria-pressed={filtreActif === filtre}
                  onClick={() => choisirFiltre(filtre.statuts)}
                >
                  {filtre.label}
                </button>
              ))}
            </div>

            <div className="form-field search-field">
              <label className="sr-only" htmlFor="recherche-demande">
                Rechercher par titre
              </label>
              <input
                id="recherche-demande"
                type="search"
                placeholder="Rechercher par titre…"
                value={recherche}
                onChange={(event) => setRecherche(event.target.value)}
              />
            </div>
          </div>

          {etat.statut === "chargement" && <Chargement message="Chargement des demandes…" />}

          {etat.statut === "erreur" && <ErreurNotice erreur={etat.erreur} onReessayer={recharger} />}

          {etat.statut === "ok" && (
            <TableDemandes demandes={etat.donnees} recherche={recherche} filtreLabel={filtreActif?.label} />
          )}
        </div>
      </div>
    </>
  );
}

interface TableDemandesProps {
  demandes: DemandeResume[];
  recherche: string;
  filtreLabel?: string;
}

function TableDemandes({ demandes, recherche, filtreLabel }: TableDemandesProps) {
  const visibles = useMemo(() => {
    const terme = normaliser(recherche.trim());
    return terme ? demandes.filter((d) => normaliser(d.titre).includes(terme)) : demandes;
  }, [demandes, recherche]);

  if (demandes.length === 0) {
    return (
      <Vide titre="Aucune demande">
        {filtreLabel && filtreLabel !== "Toutes"
          ? `Aucune demande dans la catégorie « ${filtreLabel} ».`
          : "Aucun projet n’a encore été déposé."}
      </Vide>
    );
  }

  if (visibles.length === 0) {
    return <Vide titre="Aucun résultat">Aucune demande ne correspond à « {recherche.trim()} ».</Vide>;
  }

  return (
    <>
      <p className="list-count" role="status">
        {visibles.length} demande{visibles.length > 1 ? "s" : ""}
      </p>
      <div className="table-wrapper">
        <table className="data-table">
          <caption className="sr-only">Demandes de projets de recherche</caption>
          <thead>
            <tr>
              <th scope="col">Projet</th>
              <th scope="col">Chercheur</th>
              <th scope="col">Soumis le</th>
              <th scope="col">Statut</th>
              <th scope="col">
                <span className="sr-only">Action</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {visibles.map((demande) => {
              const aExaminer = A_EXAMINER.includes(demande.statut);
              return (
                <tr key={demande.id}>
                  <td>
                    <Link className="table-link" to={`/comite/demandes/${demande.id}`}>
                      {demande.titre}
                    </Link>
                    <span className="table-sub">Projet n° {demande.id}</span>
                  </td>
                  <td className="table-muted">{demande.chercheurId}</td>
                  <td>
                    <time dateTime={demande.dateSoumission}>{formaterDate(demande.dateSoumission)}</time>
                  </td>
                  <td>
                    <StatutBadge statut={demande.statut} />
                  </td>
                  <td className="table-action">
                    <Link
                      className={`btn ${aExaminer ? "btn-primary" : "btn-secondary"} btn-sm`}
                      to={`/comite/demandes/${demande.id}`}
                      aria-label={`${aExaminer ? "Examiner" : "Consulter"} : ${demande.titre}`}
                    >
                      {aExaminer ? "Examiner" : "Consulter"}
                    </Link>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </>
  );
}
