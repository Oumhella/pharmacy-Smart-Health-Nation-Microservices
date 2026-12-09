// Espace Chercheur — dépôt d'un projet de recherche (Personne 1).
import { useState, useEffect, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ApiError } from "../../api/client";
import { creerProjet } from "../../api/projets";
import { getMonProfil } from "../../api/chercheur";
import PageBanner from "../../components/ui/PageBanner";
import {
  LIBELLES_DOMAINE,
  LIBELLES_REGION,
  LIBELLES_SEXE,
  type Domaine,
  type PerimetreRecherche,
  type Region,
  type Sexe,
} from "../../types/perimetre";

interface Option {
  valeur: string;
  libelle: string;
}

const OPTIONS_REGION: Option[] = (Object.keys(LIBELLES_REGION) as Region[]).map((valeur) => ({
  valeur,
  libelle: LIBELLES_REGION[valeur],
}));

const OPTIONS_SEXE: Option[] = (Object.keys(LIBELLES_SEXE) as Sexe[]).map((valeur) => ({
  valeur,
  libelle: LIBELLES_SEXE[valeur],
}));

const OPTIONS_DOMAINE: Option[] = (Object.keys(LIBELLES_DOMAINE) as Domaine[]).map((valeur) => ({
  valeur,
  libelle: LIBELLES_DOMAINE[valeur],
}));

/** Tranches d'âge de l'entrepôt : pas de 5 ans, puis « 85+ ». */
const TRANCHES_AGE = [
  "0-4",
  "5-9",
  "10-14",
  "15-19",
  "20-24",
  "25-29",
  "30-34",
  "35-39",
  "40-44",
  "45-49",
  "50-54",
  "55-59",
  "60-64",
  "65-69",
  "70-74",
  "75-79",
  "80-84",
  "85+",
];

/** Exemple affiché et format accepté par l'entrepôt pour chaque type de code. */
const EXEMPLES = {
  diagnostics: { exemple: "http://snomed.info/sct|44054006", motif: /^http:\/\/snomed\.info\/sct\|\d{6,18}$/ },
  mesures: { exemple: "http://loinc.org|4548-4", motif: /^http:\/\/loinc\.org\|\d{1,7}-\d$/ },
  medicaments: {
    exemple: "http://www.nlm.nih.gov/research/umls/rxnorm|6809",
    motif: /^http:\/\/www\.nlm\.nih\.gov\/research\/umls\/rxnorm\|\d{1,10}$/,
  },
} as const;

interface EtatFormulaire {
  titre: string;
  description: string;
  objectif: string;
  regions: Region[];
  dateDebut: string;
  dateFin: string;
  sexes: Sexe[];
  tranchesAge: string[];
  diagnostics: string[];
  mesures: string[];
  medicaments: string[];
  domaines: Domaine[];
  justification: string;
}

const ETAT_INITIAL: EtatFormulaire = {
  titre: "",
  description: "",
  objectif: "",
  regions: [],
  dateDebut: "",
  dateFin: "",
  sexes: [],
  tranchesAge: [],
  diagnostics: [],
  mesures: [],
  medicaments: [],
  domaines: [],
  justification: "",
};

function valider(etat: EtatFormulaire): Record<string, string> {
  const erreurs: Record<string, string> = {};
  if (!etat.titre.trim()) erreurs.titre = "Le titre est obligatoire.";
  if (!etat.description.trim()) erreurs.description = "La description est obligatoire.";
  if (etat.regions.length === 0) erreurs.regions = "Sélectionnez au moins une région.";
  if (!etat.dateDebut) erreurs.dateDebut = "La date de début est obligatoire.";
  if (!etat.dateFin) erreurs.dateFin = "La date de fin est obligatoire.";
  if (etat.dateDebut && etat.dateFin && etat.dateDebut > etat.dateFin) {
    erreurs.dateFin = "La date de fin doit être postérieure ou égale à la date de début.";
  }
  if (etat.domaines.length === 0) erreurs.domaines = "Sélectionnez au moins un domaine de données.";
  return erreurs;
}

export default function SoumissionProjetPage() {
  const navigate = useNavigate();

  // Vérification du profil au chargement de la page
  const [modalProfil, setModalProfil] = useState(false);

  useEffect(() => {
    getMonProfil()
      .catch((err) => {
        if (err instanceof ApiError && err.status === 404) {
          setModalProfil(true); // profil absent → afficher le modal
        }
      });
  }, []);

  const [etat, setEtat] = useState<EtatFormulaire>(ETAT_INITIAL);
  const [erreurs, setErreurs] = useState<Record<string, string>>({});
  const [envoi, setEnvoi] = useState(false);
  const [succes, setSucces] = useState(false);
  const [erreurApi, setErreurApi] = useState<string | null>(null);

  function modifier<K extends keyof EtatFormulaire>(champ: K, valeur: EtatFormulaire[K]) {
    setEtat((precedent) => ({ ...precedent, [champ]: valeur }));
  }

  async function envoyer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const anomalies = valider(etat);
    setErreurs(anomalies);
    if (Object.keys(anomalies).length > 0) return;

    setEnvoi(true);
    setErreurApi(null);
    const perimetreStructure: PerimetreRecherche = {
      regions: etat.regions,
      periode: { debut: etat.dateDebut, fin: etat.dateFin },
      sexes: etat.sexes,
      tranchesAge: etat.tranchesAge,
      diagnostics: etat.diagnostics,
      mesures: etat.mesures,
      medicaments: etat.medicaments,
      domaines: etat.domaines,
    };

    try {
      await creerProjet({
        titre: etat.titre.trim(),
        description: etat.description.trim(),
        objectif: etat.objectif.trim() || undefined,
        perimetre: etat.justification.trim(),
        perimetreStructure,
      });
      setSucces(true);
      window.setTimeout(() => navigate("/chercheur/projets"), 1500);
    } catch (cause) {
      setErreurApi(cause instanceof ApiError ? cause.message : "Une erreur est survenue. Réessayez.");
    } finally {
      setEnvoi(false);
    }
  }

  if (succes) {
    return (
      <>
        <PageBanner surtitre="Espace Chercheur" titre="Projet déposé" />
        <div className="page-section">
          <div className="notice notice-success notice-wide" role="status">
            <h2>Projet enregistré</h2>
            <p>Votre projet a été déposé au statut « Soumis ». Redirection vers « Mes projets »…</p>
            <Link className="btn btn-primary notice-action" to="/chercheur/projets">
              Voir mes projets
            </Link>
          </div>
        </div>
      </>
    );
  }

  return (
    <>
      {/* Modal profil incomplet */}
      {modalProfil && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="modal-titre"
          style={{
            position: "fixed", inset: 0, zIndex: 1000,
            background: "var(--color-overlay)",
            display: "flex", alignItems: "center", justifyContent: "center",
            padding: "1.5rem",
          }}
        >
          <div style={{
            background: "var(--color-surface)",
            borderRadius: "var(--radius-xl)",
            padding: "2rem",
            maxWidth: "28rem",
            width: "100%",
            boxShadow: "var(--shadow-popover)",
            display: "grid",
            gap: "1rem",
          }}>
            <div style={{ display: "flex", alignItems: "center", gap: "1rem" }}>
              <span style={{
                display: "grid", placeItems: "center",
                width: "3rem", height: "3rem", borderRadius: "50%",
                background: "var(--color-blue-soft)", color: "var(--color-blue)",
                flexShrink: 0,
              }}>
                <svg viewBox="0 0 24 24" style={{ width: "1.5rem", height: "1.5rem", stroke: "currentColor", fill: "none", strokeWidth: 2 }}>
                  <circle cx="12" cy="8" r="4" />
                  <path d="M4 20c0-4 3.6-7 8-7s8 3 8 7" />
                </svg>
              </span>
              <h2 id="modal-titre" style={{ margin: 0, fontSize: "var(--font-lg)", color: "var(--color-text)" }}>
                Profil incomplet
              </h2>
            </div>
            <p style={{ margin: 0, color: "var(--color-text-secondary)", lineHeight: 1.6 }}>
              Avant de déposer un projet de recherche, vous devez compléter votre profil professionnel
              (organisme, fonction, coordonnées).
            </p>
            <div style={{ display: "flex", gap: "0.75rem", justifyContent: "flex-end", marginTop: "0.5rem" }}>
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => navigate("/chercheur")}
              >
                Retour à l'accueil
              </button>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() => navigate("/chercheur/profil")}
              >
                Compléter mon profil
              </button>
            </div>
          </div>
        </div>
      )}
      <PageBanner
        surtitre="Espace Chercheur"
        titre="Déposer un projet"
        description="Décrivez votre projet et son périmètre de recherche. Le projet sera transmis au comité au statut « Soumis »."
      />

      <div className="page-section">
        <form className="decision-form" onSubmit={envoyer} noValidate>
          <section className="card">
            <h2 className="card-title">Informations générales</h2>

            <div className="form-field">
              <label htmlFor="titre">Titre</label>
              <input
                id="titre"
                type="text"
                value={etat.titre}
                onChange={(event) => modifier("titre", event.target.value)}
                aria-invalid={Boolean(erreurs.titre)}
                aria-describedby={erreurs.titre ? "titre-erreur" : undefined}
                disabled={envoi}
              />
              {erreurs.titre && (
                <span className="form-error" id="titre-erreur" role="alert">
                  {erreurs.titre}
                </span>
              )}
            </div>

            <div className="form-field">
              <label htmlFor="description">Description</label>
              <textarea
                id="description"
                rows={4}
                value={etat.description}
                onChange={(event) => modifier("description", event.target.value)}
                aria-invalid={Boolean(erreurs.description)}
                aria-describedby={erreurs.description ? "description-erreur" : undefined}
                disabled={envoi}
              />
              {erreurs.description && (
                <span className="form-error" id="description-erreur" role="alert">
                  {erreurs.description}
                </span>
              )}
            </div>

            <div className="form-field">
              <label htmlFor="objectif">Objectif</label>
              <textarea
                id="objectif"
                rows={3}
                value={etat.objectif}
                onChange={(event) => modifier("objectif", event.target.value)}
                disabled={envoi}
              />
            </div>
          </section>

          <section className="card">
            <h2 className="card-title">Périmètre de recherche</h2>
            <p className="form-hint">Le périmètre ne sera plus modifiable dès que le projet passe en évaluation.</p>

            <GroupeCases
              legende="Régions"
              options={OPTIONS_REGION}
              valeurs={etat.regions}
              onChange={(valeurs) => modifier("regions", valeurs as Region[])}
              erreur={erreurs.regions}
              disabled={envoi}
            />

            <div className="field-row">
              <div className="form-field">
                <label htmlFor="date-debut">Date de début</label>
                <input
                  id="date-debut"
                  type="date"
                  value={etat.dateDebut}
                  max={etat.dateFin || undefined}
                  onChange={(event) => modifier("dateDebut", event.target.value)}
                  aria-invalid={Boolean(erreurs.dateDebut)}
                  disabled={envoi}
                />
                {erreurs.dateDebut && (
                  <span className="form-error" role="alert">
                    {erreurs.dateDebut}
                  </span>
                )}
              </div>
              <div className="form-field">
                <label htmlFor="date-fin">Date de fin</label>
                <input
                  id="date-fin"
                  type="date"
                  value={etat.dateFin}
                  min={etat.dateDebut || undefined}
                  onChange={(event) => modifier("dateFin", event.target.value)}
                  aria-invalid={Boolean(erreurs.dateFin)}
                  disabled={envoi}
                />
                {erreurs.dateFin && (
                  <span className="form-error" role="alert">
                    {erreurs.dateFin}
                  </span>
                )}
              </div>
            </div>

            <GroupeCases
              legende="Sexe"
              hint="Aucune case cochée = tous les sexes."
              options={OPTIONS_SEXE}
              valeurs={etat.sexes}
              onChange={(valeurs) => modifier("sexes", valeurs as Sexe[])}
              disabled={envoi}
            />

            <GroupeCases
              legende="Tranches d'âge"
              hint="Aucune case cochée = toutes les tranches d'âge."
              options={TRANCHES_AGE.map((tranche) => ({ valeur: tranche, libelle: tranche }))}
              valeurs={etat.tranchesAge}
              onChange={(valeurs) => modifier("tranchesAge", valeurs)}
              disabled={envoi}
            />

            <ChampCodes
              id="diagnostics"
              label="Diagnostics (SNOMED)"
              exemple={EXEMPLES.diagnostics.exemple}
              motif={EXEMPLES.diagnostics.motif}
              valeurs={etat.diagnostics}
              onChange={(valeurs) => modifier("diagnostics", valeurs)}
              disabled={envoi}
            />
            <ChampCodes
              id="mesures"
              label="Mesures (LOINC)"
              exemple={EXEMPLES.mesures.exemple}
              motif={EXEMPLES.mesures.motif}
              valeurs={etat.mesures}
              onChange={(valeurs) => modifier("mesures", valeurs)}
              disabled={envoi}
            />
            <ChampCodes
              id="medicaments"
              label="Médicaments (RxNorm)"
              exemple={EXEMPLES.medicaments.exemple}
              motif={EXEMPLES.medicaments.motif}
              valeurs={etat.medicaments}
              onChange={(valeurs) => modifier("medicaments", valeurs)}
              disabled={envoi}
            />

            <GroupeCases
              legende="Domaines de données"
              options={OPTIONS_DOMAINE}
              valeurs={etat.domaines}
              onChange={(valeurs) => modifier("domaines", valeurs as Domaine[])}
              erreur={erreurs.domaines}
              disabled={envoi}
            />
          </section>

          <section className="card">
            <h2 className="card-title">Justification du périmètre</h2>
            <div className="form-field">
              <label htmlFor="justification">Justification</label>
              <textarea
                id="justification"
                rows={4}
                value={etat.justification}
                onChange={(event) => modifier("justification", event.target.value)}
                placeholder="Expliquez en quelques phrases pourquoi ce périmètre est nécessaire et proportionné à l'objectif."
                disabled={envoi}
              />
              <span className="form-hint">Ce texte est lu par le comité lors de l'évaluation.</span>
            </div>
          </section>

          {erreurApi && (
            <div className="notice notice-error notice-wide" role="alert">
              <h2>Envoi impossible</h2>
              <p>{erreurApi}</p>
            </div>
          )}

          <div className="form-actions">
            <Link className="btn btn-secondary" to="/chercheur/projets">
              Annuler
            </Link>
            <button className="btn btn-primary" type="submit" disabled={envoi}>
              {envoi ? "Envoi…" : "Envoyer"}
            </button>
          </div>
        </form>
      </div>
    </>
  );
}

interface GroupeCasesProps {
  legende: string;
  options: readonly Option[];
  valeurs: readonly string[];
  onChange: (valeurs: string[]) => void;
  erreur?: string;
  hint?: string;
  disabled?: boolean;
}

/** Groupe de cases à cocher (au moins une selon le champ ; vide = toutes pour sexe/âge). */
function GroupeCases({ legende, options, valeurs, onChange, erreur, hint, disabled }: GroupeCasesProps) {
  return (
    <fieldset className="form-field">
      <legend className="form-legend">{legende}</legend>
      {hint && <span className="form-hint">{hint}</span>}
      <div className="check-grid">
        {options.map(({ valeur, libelle }) => (
          <label key={valeur} className="check-option">
            <input
              type="checkbox"
              checked={valeurs.includes(valeur)}
              disabled={disabled}
              onChange={() =>
                onChange(
                  valeurs.includes(valeur) ? valeurs.filter((v) => v !== valeur) : [...valeurs, valeur],
                )
              }
            />
            <span>{libelle}</span>
          </label>
        ))}
      </div>
      {erreur && (
        <span className="form-error" role="alert">
          {erreur}
        </span>
      )}
    </fieldset>
  );
}

interface ChampCodesProps {
  id: string;
  label: string;
  exemple: string;
  motif: RegExp;
  valeurs: string[];
  onChange: (valeurs: string[]) => void;
  disabled?: boolean;
}

/** Saisie de codes « système|code » sous forme d'étiquettes. */
function ChampCodes({ id, label, exemple, motif, valeurs, onChange, disabled }: ChampCodesProps) {
  const [saisie, setSaisie] = useState("");
  const [erreurFormat, setErreurFormat] = useState<string | null>(null);

  function ajouter() {
    const code = saisie.trim();
    if (!code) return;
    if (!motif.test(code)) {
      setErreurFormat(`Format attendu « système|code », par ex. ${exemple}`);
      return;
    }
    if (!valeurs.includes(code)) onChange([...valeurs, code]);
    setSaisie("");
    setErreurFormat(null);
  }

  return (
    <div className="form-field">
      <label htmlFor={id}>{label}</label>
      <div className="tag-input">
        <input
          id={id}
          type="text"
          value={saisie}
          placeholder="système|code"
          disabled={disabled}
          onChange={(event) => {
            setSaisie(event.target.value);
            if (erreurFormat) setErreurFormat(null);
          }}
          onKeyDown={(event) => {
            if (event.key === "Enter") {
              event.preventDefault();
              ajouter();
            }
          }}
        />
        <button className="btn btn-secondary btn-sm" type="button" onClick={ajouter} disabled={disabled}>
          Ajouter
        </button>
      </div>

      {valeurs.length > 0 && (
        <ul className="tag-list">
          {valeurs.map((code) => (
            <li key={code} className="tag">
              <span>{code}</span>
              <button
                className="tag-remove"
                type="button"
                aria-label={`Retirer ${code}`}
                disabled={disabled}
                onClick={() => onChange(valeurs.filter((valeur) => valeur !== code))}
              >
                ×
              </button>
            </li>
          ))}
        </ul>
      )}

      <span className="form-hint">Exemple : {exemple}</span>
      {erreurFormat && (
        <span className="form-error" role="alert">
          {erreurFormat}
        </span>
      )}
    </div>
  );
}
