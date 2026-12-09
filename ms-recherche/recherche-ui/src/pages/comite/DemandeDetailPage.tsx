// Espace Comité — détail d'une demande (Personne 2).
// Attention : ouvrir une demande SOUMIS la fait passer à EN_EVALUATION (règle du backend).
import { Link, useLocation, useParams } from "react-router-dom";
import { getDemande } from "../../api/comite";
import PageBanner from "../../components/ui/PageBanner";
import PerimetreResume from "../../components/ui/PerimetreResume";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice } from "../../components/ui/Etats";
import { formaterDate, formaterDateHeure } from "../../components/ui/format";
import { useApi } from "../../hooks/useApi";
import type { DemandeDetail } from "../../types/comite";
import { estAExaminer, lireIdProjet, type EtatDecisionEnregistree } from "./comiteCommun";

export default function DemandeDetailPage() {
  const { id } = useParams();
  const { etat, recharger } = useApi(async () => getDemande(lireIdProjet(id)), [id]);

  if (etat.statut === "chargement") {
    return (
      <div className="page-section">
        <Chargement message="Chargement de la demande…" />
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

  return <Detail demande={etat.donnees} />;
}

function LienRetour() {
  return (
    <Link className="back-link" to="/comite/demandes">
      <span aria-hidden="true">←</span> Retour aux demandes
    </Link>
  );
}

function Detail({ demande }: { demande: DemandeDetail }) {
  const etatNavigation = useLocation().state as EtatDecisionEnregistree | null;
  const decisionEnregistree = etatNavigation?.decisionEnregistree;
  const aExaminer = estAExaminer(demande.statut);
  const lienDecision = `/comite/demandes/${demande.id}/decision`;

  return (
    <>
      <PageBanner
        surtitre={`Projet n° ${demande.id}`}
        titre={demande.titre}
        description={
          <>
            Soumis le {formaterDate(demande.dateSoumission)} par <strong>{demande.chercheurId}</strong>
          </>
        }
        actions={
          aExaminer ? (
            <Link className="btn btn-primary" to={lienDecision}>
              Rendre une décision <span aria-hidden="true">→</span>
            </Link>
          ) : undefined
        }
      />

      <div className="page-section">
        <LienRetour />
        {decisionEnregistree && (
          <div className="notice notice-success notice-wide" role="status">
            <h2>Décision enregistrée</h2>
            <p>
              Le projet a été {decisionEnregistree.decision === "ACCEPTE" ? "accepté" : "refusé"}. Le chercheur
              pourra consulter cette décision depuis son espace.
            </p>
          </div>
        )}

        <div className="detail-grid">
          <div className="detail-main">
            <section className="card" aria-labelledby="presentation-heading">
              <h2 className="card-title" id="presentation-heading">
                Présentation du projet
              </h2>
              <h3 className="detail-label">Description</h3>
              <p className="detail-text">{demande.description}</p>
              <h3 className="detail-label">Objectif</h3>
              <p className="detail-text">{demande.objectif || <em className="detail-empty">Non précisé</em>}</p>
            </section>

            <section className="card" aria-labelledby="perimetre-heading">
              <h2 className="card-title" id="perimetre-heading">
                Périmètre de recherche
              </h2>
              <h3 className="detail-label">Critères appliqués à l’entrepôt</h3>
              {demande.perimetreStructure ? (
                <PerimetreResume perimetre={demande.perimetreStructure} />
              ) : (
                <p className="detail-text detail-empty">
                  Périmètre structuré non renseigné : aucune donnée ne pourra être extraite pour ce projet.
                </p>
              )}
              <h3 className="detail-label">Justification du chercheur</h3>
              <p className="detail-text">
                {demande.perimetre || <em className="detail-empty">Non précisée par le chercheur</em>}
              </p>
              <p className="form-hint">
                Vérifiez que la population, les régions, la période et les données demandées sont proportionnées à
                l’objectif : en cas d’acceptation, ce sont exactement ces critères qui seront appliqués à l’entrepôt.
              </p>
            </section>

            <section className="card" aria-labelledby="historique-heading">
              <h2 className="card-title" id="historique-heading">
                Historique des décisions
              </h2>
              {demande.decisions.length === 0 ? (
                <p className="detail-text detail-empty">Aucune décision n’a encore été rendue pour ce projet.</p>
              ) : (
                <ol className="timeline">
                  {demande.decisions.map((decision) => (
                    <li key={decision.id} className={`timeline-item timeline-${decision.decision.toLowerCase()}`}>
                      <div className="timeline-head">
                        <StatutBadge statut={decision.decision} />
                        <time dateTime={decision.dateDecision}>{formaterDateHeure(decision.dateDecision)}</time>
                      </div>
                      <p className="timeline-meta">Par {decision.membreComiteId}</p>
                      {decision.commentaire && <blockquote className="timeline-comment">{decision.commentaire}</blockquote>}
                    </li>
                  ))}
                </ol>
              )}
            </section>
          </div>

          <aside className="detail-aside" aria-label="Informations de la demande">
            <section className="card">
              <h2 className="card-title">Informations</h2>
              <dl className="info-list">
                <div>
                  <dt>Statut</dt>
                  <dd>
                    <StatutBadge statut={demande.statut} />
                  </dd>
                </div>
                <div>
                  <dt>Chercheur</dt>
                  <dd>{demande.chercheurId}</dd>
                </div>
                <div>
                  <dt>Soumis le</dt>
                  <dd>{formaterDate(demande.dateSoumission)}</dd>
                </div>
                <div>
                  <dt>Dernière mise à jour</dt>
                  <dd>{formaterDateHeure(demande.dateMiseAJour)}</dd>
                </div>
              </dl>
            </section>

            {aExaminer ? (
              <section className="card cta-card">
                <h2 className="card-title">Prêt à décider ?</h2>
                <p className="detail-text">Acceptez ou refusez ce projet. La décision sera définitive.</p>
                <Link className="btn btn-primary btn-block" to={lienDecision}>
                  Rendre une décision
                </Link>
              </section>
            ) : (
              <section className="card">
                <h2 className="card-title">Décision rendue</h2>
                <p className="detail-text">Ce projet a reçu une décision définitive et ne peut plus être modifié.</p>
              </section>
            )}
          </aside>
        </div>
      </div>
    </>
  );
}
