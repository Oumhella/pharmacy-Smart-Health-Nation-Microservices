// Espace Comité — page d'accueil (Personne 2).
import { Link } from "react-router-dom";
import { listerDemandes } from "../../api/comite";
import PageBanner from "../../components/ui/PageBanner";
import StatutBadge from "../../components/ui/StatutBadge";
import { Chargement, ErreurNotice, Vide } from "../../components/ui/Etats";
import { formaterDate } from "../../components/ui/format";
import { useApi } from "../../hooks/useApi";
import type { StatutProjet } from "../../types/projet";
import type { DemandeResume } from "../../types/comite";

const A_EXAMINER: StatutProjet[] = ["SOUMIS", "EN_EVALUATION"];
const NB_EN_ATTENTE_AFFICHEES = 3;

/** Lien vers la liste filtrée (mêmes paramètres que l'API : ?statut=...&statut=...). */
function lienDemandes(statuts: StatutProjet[]): string {
  const query = new URLSearchParams();
  statuts.forEach((statut) => query.append("statut", statut));
  return `/comite/demandes?${query}`;
}

function joursDepuis(iso: string): number {
  return Math.max(0, Math.floor((Date.now() - new Date(iso).getTime()) / (24 * 60 * 60 * 1000)));
}

function libelleAttente(iso: string): string {
  const jours = joursDepuis(iso);
  if (jours === 0) return "Soumise aujourd’hui";
  return `En attente depuis ${jours} jour${jours > 1 ? "s" : ""}`;
}

function compter(demandes: DemandeResume[], statuts: StatutProjet[]): number {
  return demandes.filter((d) => statuts.includes(d.statut)).length;
}

export default function ComiteAccueilPage() {
  const { etat, recharger } = useApi(() => listerDemandes(), []);

  return (
    <>
      <PageBanner
        surtitre="Gouvernance et évaluation"
        titre="Espace Comité de recherche"
        description="Examinez les projets de recherche soumis par les chercheurs et rendez les décisions du comité."
        actions={
          <Link className="btn btn-primary" to={lienDemandes(A_EXAMINER)}>
            Examiner les demandes <span aria-hidden="true">→</span>
          </Link>
        }
      />

      <div className="page-section">
        {etat.statut === "chargement" && <Chargement message="Chargement des demandes…" />}

        {etat.statut === "erreur" && <ErreurNotice erreur={etat.erreur} onReessayer={recharger} />}

        {etat.statut === "ok" && <Tableau demandes={etat.donnees} />}
      </div>
    </>
  );
}

function Tableau({ demandes }: { demandes: DemandeResume[] }) {
  const indicateurs: { label: string; valeur: number; statuts: StatutProjet[]; accent: string }[] = [
    { label: "Demandes à examiner", valeur: compter(demandes, A_EXAMINER), statuts: A_EXAMINER, accent: "slate" },
    { label: "Nouvelles demandes", valeur: compter(demandes, ["SOUMIS"]), statuts: ["SOUMIS"], accent: "blue" },
    { label: "Projets acceptés", valeur: compter(demandes, ["ACCEPTE"]), statuts: ["ACCEPTE"], accent: "turquoise" },
    { label: "Projets refusés", valeur: compter(demandes, ["REFUSE"]), statuts: ["REFUSE"], accent: "danger" },
  ];

  // La liste de l'API est déjà triée de la plus ancienne à la plus récente.
  const enAttente = demandes.filter((d) => A_EXAMINER.includes(d.statut)).slice(0, NB_EN_ATTENTE_AFFICHEES);

  return (
    <>
      <ul className="stats-grid" aria-label="Indicateurs du comité">
        {indicateurs.map((indicateur) => (
          <li key={indicateur.label}>
            <Link className={`stat-card stat-${indicateur.accent}`} to={lienDemandes(indicateur.statuts)}>
              <strong className="stat-value">{new Intl.NumberFormat("fr-MA").format(indicateur.valeur)}</strong>
              <span className="stat-label">{indicateur.label}</span>
            </Link>
          </li>
        ))}
      </ul>

      <section className="home-section" aria-labelledby="attente-heading">
        <div className="section-heading">
          <span className="heading-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none">
              <circle cx="12" cy="12" r="8" />
              <path d="M12 8v4l3 2" />
            </svg>
          </span>
          <div>
            <span className="section-eyebrow">À traiter en priorité</span>
            <h2 id="attente-heading">Demandes en attente</h2>
            <p>Les demandes les plus anciennes, à examiner en premier.</p>
          </div>
          {enAttente.length > 0 && (
            <Link className="btn btn-secondary heading-action" to={lienDemandes(A_EXAMINER)}>
              Tout voir
            </Link>
          )}
        </div>

        {enAttente.length === 0 ? (
          <Vide titre="Aucune demande en attente">Toutes les demandes ont reçu une décision du comité.</Vide>
        ) : (
          <ul className="pending-list">
            {enAttente.map((demande) => (
              <li key={demande.id}>
                <Link className="pending-item" to={`/comite/demandes/${demande.id}`}>
                  <span className="pending-top">
                    <StatutBadge statut={demande.statut} />
                    <time className="pending-date" dateTime={demande.dateSoumission}>
                      {formaterDate(demande.dateSoumission)}
                    </time>
                  </span>
                  <strong className="pending-title">{demande.titre}</strong>
                  <span className="pending-wait">{libelleAttente(demande.dateSoumission)}</span>
                  <span className="pending-action">
                    Examiner <span aria-hidden="true">→</span>
                  </span>
                </Link>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card rules-card" aria-labelledby="regles-heading">
        <h2 className="card-title" id="regles-heading">
          Règles d’examen
        </h2>
        <ul className="rules-list">
          <li>
            <strong>Prise en charge.</strong> Ouvrir une demande soumise la passe automatiquement « En évaluation ».
          </li>
          <li>
            <strong>Refus motivé.</strong> Un commentaire est obligatoire pour refuser un projet ; il est facultatif
            pour l’accepter.
          </li>
          <li>
            <strong>Décision définitive.</strong> Une fois accepté ou refusé, un projet ne peut plus être modifié.
          </li>
        </ul>
      </section>
    </>
  );
}
