// Espace Chercheur — détail d'un projet (Personne 1).
import { Link, useParams } from "react-router-dom";
import { ApiError } from "../../api/client";
import { getProjet } from "../../api/projets";
import PageBanner from "../../components/ui/PageBanner";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice } from "../../components/ui/Etats";
import { formaterDate, formaterDateHeure } from "../../components/ui/format";
import { useApi } from "../../hooks/useApi";
import PerimetreResume from "../../components/ui/PerimetreResume";
import type { ProjetDetail } from "../../types/projet";

/** Identifiant de projet lu dans l'URL ; une valeur invalide donne une erreur 404 lisible. */
function lireId(brut: string | undefined): number {
  const id = Number(brut);
  if (!Number.isInteger(id) || id <= 0) {
    throw new ApiError(404, "Projet introuvable");
  }
  return id;
}

export default function ProjetDetailPage() {
  const { id } = useParams();
  const { etat, recharger } = useApi(async () => getProjet(lireId(id)), [id]);

  if (etat.statut === "chargement") {
    return (
      <div className="page-section">
        <Chargement message="Chargement du projet…" />
      </div>
    );
  }

  if (etat.statut === "erreur") {
    return (
      <div className="page-section">
        <LienRetour />
        <ErreurNotice erreur={etat.erreur} onReessayer={recharger} />
      </div>
    );
  }

  return <Detail projet={etat.donnees} />;
}

function LienRetour() {
  return (
    <Link className="back-link" to="/chercheur/projets">
      <span aria-hidden="true">←</span> Retour à mes projets
    </Link>
  );
}

function Detail({ projet }: { projet: ProjetDetail }) {
  return (
    <>
      <PageBanner
        surtitre={`Projet n° ${projet.id}`}
        titre={projet.titre}
        description={
          <>
            Déposé le {formaterDate(projet.dateSoumission)} · <StatutBadge statut={projet.statut} />
          </>
        }
      />

      <div className="page-section">
        <LienRetour />

        <div className="detail-grid">
          <div className="detail-main">
            <section className="card" aria-labelledby="presentation-heading">
              <h2 className="card-title" id="presentation-heading">
                Présentation du projet
              </h2>
              <h3 className="detail-label">Description</h3>
              <p className="detail-text">{projet.description}</p>
              <h3 className="detail-label">Objectif</h3>
              <p className="detail-text">{projet.objectif || <em className="detail-empty">Non précisé</em>}</p>
            </section>

            <section className="card" aria-labelledby="perimetre-heading">
              <h2 className="card-title" id="perimetre-heading">
                Périmètre de recherche
              </h2>
              {projet.perimetreStructure ? (
                <PerimetreResume perimetre={projet.perimetreStructure} />
              ) : (
                <p className="detail-text detail-empty">Périmètre structuré non renseigné.</p>
              )}
            </section>

            <section className="card" aria-labelledby="justification-heading">
              <h2 className="card-title" id="justification-heading">
                Justification du périmètre
              </h2>
              <p className="detail-text">
                {projet.perimetre || <em className="detail-empty">Non précisée</em>}
              </p>
            </section>

            <section className="card" aria-labelledby="decision-heading">
              <h2 className="card-title" id="decision-heading">
                Décision du comité
              </h2>
              {projet.decisions.length === 0 ? (
                <p className="detail-text detail-empty">En attente de décision.</p>
              ) : (
                <ol className="timeline">
                  {projet.decisions.map((decision) => (
                    <li key={decision.id} className={`timeline-item timeline-${decision.decision.toLowerCase()}`}>
                      <div className="timeline-head">
                        <StatutBadge statut={decision.decision} />
                        <time dateTime={decision.dateDecision}>
                          {formaterDateHeure(decision.dateDecision)}
                        </time>
                      </div>
                      <p className="timeline-meta">Par {decision.membreComiteId}</p>
                      {decision.commentaire && (
                        <blockquote className="timeline-comment">{decision.commentaire}</blockquote>
                      )}
                    </li>
                  ))}
                </ol>
              )}
            </section>
          </div>

          <aside className="detail-aside" aria-label="Informations du projet">
            <section className="card">
              <h2 className="card-title">Informations</h2>
              <dl className="info-list">
                <div>
                  <dt>Statut</dt>
                  <dd>
                    <StatutBadge statut={projet.statut} />
                  </dd>
                </div>
                <div>
                  <dt>Déposé le</dt>
                  <dd>{formaterDate(projet.dateSoumission)}</dd>
                </div>
                <div>
                  <dt>Dernière mise à jour</dt>
                  <dd>{formaterDateHeure(projet.dateMiseAJour)}</dd>
                </div>
              </dl>
            </section>
          </aside>
        </div>
      </div>
    </>
  );
}
