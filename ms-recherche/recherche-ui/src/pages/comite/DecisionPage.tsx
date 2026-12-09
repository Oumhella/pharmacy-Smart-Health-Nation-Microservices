// Espace Comité — décision sur une demande (Personne 2).
// Règles (identiques au backend) : commentaire obligatoire en cas de refus, 2000 caractères maximum,
// décision possible seulement sur un projet SOUMIS ou EN_EVALUATION, décision définitive.
import { useState, type FormEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { ApiError } from "../../api/client";
import { enregistrerDecision, getDemande } from "../../api/comite";
import PageBanner from "../../components/ui/PageBanner";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice } from "../../components/ui/Etats";
import { useApi } from "../../hooks/useApi";
import type { TypeDecision } from "../../types/projet";
import type { DemandeDetail } from "../../types/comite";
import { estAExaminer, lireIdProjet, type EtatDecisionEnregistree } from "./comiteCommun";

const COMMENTAIRE_MAX = 2000;

export default function DecisionPage() {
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
        <Link className="back-link" to="/comite/demandes">
          <span aria-hidden="true">←</span> Retour aux demandes
        </Link>
        <ErreurNotice erreur={etat.erreur} onReessayer={recharger} />
      </div>
    );
  }

  return <FormulaireDecision demande={etat.donnees} />;
}

function FormulaireDecision({ demande }: { demande: DemandeDetail }) {
  const navigate = useNavigate();
  const [choix, setChoix] = useState<TypeDecision | null>(null);
  const [commentaire, setCommentaire] = useState("");
  const [confirmation, setConfirmation] = useState(false);
  const [envoi, setEnvoi] = useState(false);
  const [erreurServeur, setErreurServeur] = useState<ApiError | Error | null>(null);
  const [tentative, setTentative] = useState(false);

  const lienDetail = `/comite/demandes/${demande.id}`;

  const commentaireNettoye = commentaire.trim();
  const erreurChoix = !choix ? "Choisissez d’accepter ou de refuser le projet." : null;
  const erreurCommentaire =
    choix === "REFUSE" && !commentaireNettoye
      ? "Le commentaire est obligatoire en cas de refus : indiquez le motif au chercheur."
      : commentaire.length > COMMENTAIRE_MAX
        ? `Le commentaire ne doit pas dépasser ${COMMENTAIRE_MAX} caractères.`
        : null;
  const formulaireValide = !erreurChoix && !erreurCommentaire;

  if (!estAExaminer(demande.statut)) {
    return (
      <>
        <PageBanner surtitre={`Projet n° ${demande.id}`} titre={demande.titre} />
        <div className="page-section">
          <div className="notice notice-wide" role="status">
            <h2>Décision déjà rendue</h2>
            <p>
              Ce projet est <StatutBadge statut={demande.statut} /> : la décision est définitive.
            </p>
            <Link className="btn btn-secondary notice-action" to={lienDetail}>
              Voir le détail du projet
            </Link>
          </div>
        </div>
      </>
    );
  }

  function demanderConfirmation(event: FormEvent) {
    event.preventDefault();
    setTentative(true);
    setErreurServeur(null);
    if (formulaireValide) setConfirmation(true);
  }

  async function confirmer() {
    if (!choix) return;
    setEnvoi(true);
    setErreurServeur(null);
    try {
      const decision = await enregistrerDecision(demande.id, {
        decision: choix,
        commentaire: commentaireNettoye || undefined,
      });
      const etat: EtatDecisionEnregistree = { decisionEnregistree: decision };
      navigate(lienDetail, { replace: true, state: etat });
    } catch (erreur) {
      setErreurServeur(erreur instanceof Error ? erreur : new Error(String(erreur)));
      setConfirmation(false);
      setEnvoi(false);
    }
  }

  const libelleChoix = choix === "ACCEPTE" ? "accepter" : "refuser";

  return (
    <>
      <PageBanner
        surtitre={`Projet n° ${demande.id} · Décision du comité`}
        titre={demande.titre}
        description="Acceptez ou refusez ce projet de recherche. Votre décision sera définitive et visible par le chercheur."
      />

      <div className="page-section">
        <Link className="back-link" to={lienDetail}>
          <span aria-hidden="true">←</span> Retour au détail du projet
        </Link>

        {erreurServeur && <ErreurDecision erreur={erreurServeur} lienDetail={lienDetail} />}

        <form className="card decision-form" onSubmit={demanderConfirmation} noValidate>
          <fieldset className="decision-fieldset" disabled={confirmation || envoi}>
            <legend className="form-legend">Votre décision</legend>
            <div className="decision-options">
              <label className={`decision-option decision-accepte ${choix === "ACCEPTE" ? "is-selected" : ""}`}>
                <input
                  type="radio"
                  name="decision"
                  value="ACCEPTE"
                  checked={choix === "ACCEPTE"}
                  onChange={() => setChoix("ACCEPTE")}
                />
                <span className="decision-icon" aria-hidden="true">
                  <svg viewBox="0 0 24 24" fill="none">
                    <path d="m5 12 4 4 10-10" />
                  </svg>
                </span>
                <span>
                  <strong>Accepter le projet</strong>
                  <span className="form-hint">Le chercheur pourra accéder aux données autorisées.</span>
                </span>
              </label>

              <label className={`decision-option decision-refuse ${choix === "REFUSE" ? "is-selected" : ""}`}>
                <input
                  type="radio"
                  name="decision"
                  value="REFUSE"
                  checked={choix === "REFUSE"}
                  onChange={() => setChoix("REFUSE")}
                />
                <span className="decision-icon" aria-hidden="true">
                  <svg viewBox="0 0 24 24" fill="none">
                    <path d="M6 6l12 12M18 6 6 18" />
                  </svg>
                </span>
                <span>
                  <strong>Refuser le projet</strong>
                  <span className="form-hint">Un motif doit être communiqué au chercheur.</span>
                </span>
              </label>
            </div>
            {tentative && erreurChoix && <p className="form-error">{erreurChoix}</p>}

            <div className="form-field decision-comment">
              <label htmlFor="commentaire">
                Commentaire {choix === "REFUSE" ? "(obligatoire)" : "(facultatif)"}
              </label>
              <textarea
                id="commentaire"
                rows={6}
                value={commentaire}
                maxLength={COMMENTAIRE_MAX}
                aria-invalid={tentative && !!erreurCommentaire}
                aria-describedby="commentaire-aide"
                placeholder={
                  choix === "REFUSE"
                    ? "Expliquez au chercheur le motif du refus (périmètre, protocole, confidentialité…)"
                    : "Remarques éventuelles pour le chercheur"
                }
                onChange={(event) => setCommentaire(event.target.value)}
              />
              <span className="form-hint comment-counter" id="commentaire-aide">
                {commentaire.length} / {COMMENTAIRE_MAX} caractères
              </span>
              {tentative && erreurCommentaire && <p className="form-error">{erreurCommentaire}</p>}
            </div>
          </fieldset>

          {!confirmation ? (
            <div className="form-actions">
              <Link className="btn btn-secondary" to={lienDetail}>
                Annuler
              </Link>
              <button className="btn btn-primary" type="submit">
                Valider la décision
              </button>
            </div>
          ) : (
            <div className={`confirm-box confirm-${choix?.toLowerCase()}`} role="alertdialog" aria-labelledby="confirm-titre">
              <h2 id="confirm-titre">Confirmer : {libelleChoix} ce projet ?</h2>
              <p>
                Cette décision est <strong>définitive</strong> : le projet ne pourra plus être modifié.
                {commentaireNettoye && (
                  <>
                    {" "}
                    Commentaire transmis : « {commentaireNettoye} »
                  </>
                )}
              </p>
              <div className="form-actions">
                <button className="btn btn-secondary" type="button" disabled={envoi} onClick={() => setConfirmation(false)}>
                  Modifier
                </button>
                <button
                  className={`btn ${choix === "ACCEPTE" ? "btn-success" : "btn-danger"}`}
                  type="button"
                  disabled={envoi}
                  onClick={confirmer}
                  autoFocus
                >
                  {envoi ? "Enregistrement…" : `Confirmer : ${libelleChoix}`}
                </button>
              </div>
            </div>
          )}
        </form>
      </div>
    </>
  );
}

/** Erreur à l'enregistrement : 409 (déjà décidé) a un message dédié. */
function ErreurDecision({ erreur, lienDetail }: { erreur: Error; lienDetail: string }) {
  if (erreur instanceof ApiError && erreur.status === 409) {
    return (
      <div className="notice notice-error notice-wide" role="alert">
        <h2>Décision déjà rendue</h2>
        <p>Un autre membre du comité vient de décider sur ce projet. {erreur.message}.</p>
        <Link className="btn btn-secondary notice-action" to={lienDetail}>
          Voir la décision
        </Link>
      </div>
    );
  }
  return (
    <div className="notice-wide">
      <ErreurNotice erreur={erreur} />
    </div>
  );
}
