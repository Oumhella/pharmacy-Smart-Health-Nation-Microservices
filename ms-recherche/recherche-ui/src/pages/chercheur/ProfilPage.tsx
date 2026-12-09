// Espace Chercheur — formulaire de profil professionnel (Personne 1).
import { useState, type FormEvent, type ChangeEvent } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import {
  type ChercheurRequest,
  type ChercheurResponse,
  enregistrerProfil,
  getMonProfil,
  uploadJustificatif,
} from "../../api/chercheur";
import { ApiError } from "../../api/client";
import PageBanner from "../../components/ui/PageBanner";
import { useApi } from "../../hooks/useApi";

// ---------------------------------------------------------------------------
// Validations
// ---------------------------------------------------------------------------
const ORCID_REGEX = /^\d{4}-\d{4}-\d{4}-\d{3}[\dX]$/;
const TEL_REGEX = /^\+212\s[67]\d{2}\s\d{3}\s\d{3}$/;
const URL_REGEX = /^https?:\/\/.+/;
const TYPES_ACCEPTES = ["application/pdf", "image/jpeg", "image/png"];
const TAILLE_MAX_MO = 5;

function valider(etat: EtatFormulaire): Record<string, string> {
  const erreurs: Record<string, string> = {};
  if (!etat.organisme.trim()) erreurs.organisme = "L'organisme est obligatoire.";
  if (!etat.fonction.trim()) erreurs.fonction = "La fonction est obligatoire.";
  if (etat.orcid && !ORCID_REGEX.test(etat.orcid.trim()))
    erreurs.orcid = "Format attendu : 0000-0000-0000-0001 (dernier caractère peut être X)";
  if (etat.telephone && !TEL_REGEX.test(etat.telephone.trim()))
    erreurs.telephone = "Format attendu : +212 612 345 678";
  if (etat.lienPublications && !URL_REGEX.test(etat.lienPublications.trim()))
    erreurs.lienPublications = "Le lien doit commencer par http:// ou https://";
  return erreurs;
}

// ---------------------------------------------------------------------------
// Types
// ---------------------------------------------------------------------------
interface EtatFormulaire {
  organisme: string;
  fonction: string;
  specialite: string;
  diplome: string;
  orcid: string;
  telephone: string;
  lienPublications: string;
}

const ETAT_INITIAL: EtatFormulaire = {
  organisme: "", fonction: "", specialite: "",
  diplome: "", orcid: "", telephone: "", lienPublications: "",
};

function profilVersFormulaire(p: ChercheurResponse): EtatFormulaire {
  return {
    organisme: p.organisme ?? "",
    fonction: p.fonction ?? "",
    specialite: p.specialite ?? "",
    diplome: p.diplome ?? "",
    orcid: p.orcid ?? "",
    telephone: p.telephone ?? "",
    lienPublications: p.lienPublications ?? "",
  };
}

// ---------------------------------------------------------------------------
// Page
// ---------------------------------------------------------------------------
export default function ProfilPage() {
  const navigate = useNavigate();
  const location = useLocation();
  // Si on vient d'une redirection (RequireProfil), retourner à la page d'origine
  const retour = (location.state as { from?: { pathname: string } } | null)?.from?.pathname ?? "/chercheur";
  const [etat, setEtat] = useState<EtatFormulaire>(ETAT_INITIAL);
  const [erreurs, setErreurs] = useState<Record<string, string>>({});
  const [envoi, setEnvoi] = useState(false);
  const [succes, setSucces] = useState(false);
  const [erreurApi, setErreurApi] = useState<string | null>(null);
  const [estNouveauProfil, setEstNouveauProfil] = useState(true);
  const [justificatifExistant, setJustificatifExistant] = useState<string | null>(null);

  // Fichier upload
  const [fichierSelectionne, setFichierSelectionne] = useState<File | null>(null);
  const [erreurFichier, setErreurFichier] = useState<string | null>(null);
  const [uploadEnCours, setUploadEnCours] = useState(false);
  const [uploadSucces, setUploadSucces] = useState(false);

  // Charge le profil existant
  useApi(async () => {
    try {
      const profil = await getMonProfil();
      setEtat(profilVersFormulaire(profil));
      setJustificatifExistant(profil.justificatifNom);
      setEstNouveauProfil(false);
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) setEstNouveauProfil(true);
    }
    return null;
  }, []);

  function modifier<K extends keyof EtatFormulaire>(champ: K, valeur: string) {
    setEtat((p) => ({ ...p, [champ]: valeur }));
    if (erreurs[champ]) setErreurs((e) => { const c = { ...e }; delete c[champ]; return c; });
  }

  function choisirFichier(event: ChangeEvent<HTMLInputElement>) {
    const fichier = event.target.files?.[0] ?? null;
    setErreurFichier(null);
    setUploadSucces(false);
    if (!fichier) { setFichierSelectionne(null); return; }
    if (!TYPES_ACCEPTES.includes(fichier.type)) {
      setErreurFichier("Format non autorisé. Choisissez un PDF, JPEG ou PNG.");
      setFichierSelectionne(null); return;
    }
    if (fichier.size > TAILLE_MAX_MO * 1024 * 1024) {
      setErreurFichier(`Le fichier dépasse ${TAILLE_MAX_MO} Mo.`);
      setFichierSelectionne(null); return;
    }
    setFichierSelectionne(fichier);
  }

  async function envoyerFichier() {
    if (!fichierSelectionne) return;
    setUploadEnCours(true);
    setErreurFichier(null);
    try {
      const profil = await uploadJustificatif(fichierSelectionne);
      setJustificatifExistant(profil.justificatifNom);
      setFichierSelectionne(null);
      setUploadSucces(true);
    } catch (cause) {
      setErreurFichier(cause instanceof ApiError ? cause.message : "Erreur lors de l'upload.");
    } finally {
      setUploadEnCours(false);
    }
  }

  async function envoyer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const anomalies = valider(etat);
    setErreurs(anomalies);
    if (Object.keys(anomalies).length > 0) return;

    setEnvoi(true);
    setErreurApi(null);
    const request: ChercheurRequest = {
      organisme: etat.organisme.trim(),
      fonction: etat.fonction.trim(),
      specialite: etat.specialite.trim() || undefined,
      diplome: etat.diplome.trim() || undefined,
      orcid: etat.orcid.trim() || undefined,
      telephone: etat.telephone.trim() || undefined,
      lienPublications: etat.lienPublications.trim() || undefined,
    };
    try {
      await enregistrerProfil(request);
      setSucces(true);
      window.setTimeout(() => navigate(retour), 1500);
    } catch (cause) {
      setErreurApi(cause instanceof ApiError ? cause.message : "Une erreur est survenue. Réessayez.");
    } finally {
      setEnvoi(false);
    }
  }

  if (succes) {
    return (
      <>
        <PageBanner surtitre="Espace Chercheur" titre="Profil enregistré" />
        <div className="page-section">
          <div className="notice notice-success notice-wide" role="status">
            <h2>Profil enregistré</h2>
            <p>Votre profil a été enregistré. Redirection vers l'accueil…</p>
          </div>
        </div>
      </>
    );
  }

  return (
    <>
      <PageBanner
        surtitre="Espace Chercheur"
        titre={estNouveauProfil ? "Complétez votre profil" : "Mon profil professionnel"}
        description={
          estNouveauProfil
            ? "Avant de déposer votre premier projet, complétez votre profil. Ces informations restent confidentielles."
            : "Mettez à jour vos informations professionnelles."
        }
      />

      <div className="page-section">
        {estNouveauProfil && (
          <div className="notice notice-wide" style={{ marginBottom: "1.5rem" }}>
            <h2>Première connexion</h2>
            <p>Votre compte a été créé. Renseignez votre profil professionnel pour accéder au dépôt de projets.</p>
          </div>
        )}

        <form onSubmit={envoyer} noValidate>

          {/* ---------------------------------------------------------------- */}
          {/* Section 1 — Informations professionnelles                        */}
          {/* ---------------------------------------------------------------- */}
          <section className="card">
            <h2 className="card-title">Informations professionnelles</h2>

            <Champ id="organisme" label="Organisme / Institution" requis erreur={erreurs.organisme}>
              <input id="organisme" type="text"
                placeholder="ex. Université Mohammed V – Faculté de Médecine"
                value={etat.organisme}
                onChange={(e) => modifier("organisme", e.target.value)}
                aria-invalid={Boolean(erreurs.organisme)} disabled={envoi} />
            </Champ>

            <Champ id="fonction" label="Fonction / Titre" requis erreur={erreurs.fonction}>
              <input id="fonction" type="text"
                placeholder="ex. Professeur de médecine interne"
                value={etat.fonction}
                onChange={(e) => modifier("fonction", e.target.value)}
                aria-invalid={Boolean(erreurs.fonction)} disabled={envoi} />
            </Champ>

            <Champ id="specialite" label="Spécialité médicale">
              <input id="specialite" type="text"
                placeholder="ex. Endocrinologie, Cardiologie…"
                value={etat.specialite}
                onChange={(e) => modifier("specialite", e.target.value)}
                disabled={envoi} />
            </Champ>

            <Champ id="diplome" label="Diplôme le plus élevé">
              <input id="diplome" type="text"
                placeholder="ex. Doctorat en médecine, PhD en épidémiologie…"
                value={etat.diplome}
                onChange={(e) => modifier("diplome", e.target.value)}
                disabled={envoi} />
            </Champ>
          </section>

          {/* ---------------------------------------------------------------- */}
          {/* Section 2 — Coordonnées et identifiants                          */}
          {/* ---------------------------------------------------------------- */}
          <section className="card">
            <h2 className="card-title">Coordonnées et identifiants</h2>

            <Champ id="telephone" label="Téléphone professionnel"
              aide="Utilisé uniquement pour le suivi de votre dossier." erreur={erreurs.telephone}>
              <input id="telephone" type="tel"
                placeholder="+212 612 345 678"
                value={etat.telephone}
                onChange={(e) => modifier("telephone", e.target.value)}
                aria-invalid={Boolean(erreurs.telephone)} disabled={envoi} />
            </Champ>

            <Champ id="orcid" label="Identifiant ORCID"
              aide="Votre identifiant chercheur international. Format : 0000-0000-0000-0001"
              erreur={erreurs.orcid}>
              <input id="orcid" type="text"
                placeholder="0000-0000-0000-0001"
                value={etat.orcid}
                onChange={(e) => modifier("orcid", e.target.value)}
                aria-invalid={Boolean(erreurs.orcid)} disabled={envoi} />
            </Champ>

            <Champ id="lienPublications" label="Lien de publications"
              aide="URL vers votre profil Google Scholar, ResearchGate, HAL, etc."
              erreur={erreurs.lienPublications}>
              <input id="lienPublications" type="url"
                placeholder="https://scholar.google.com/…"
                value={etat.lienPublications}
                onChange={(e) => modifier("lienPublications", e.target.value)}
                aria-invalid={Boolean(erreurs.lienPublications)} disabled={envoi} />
            </Champ>
          </section>

          {/* ---------------------------------------------------------------- */}
          {/* Section 3 — Justificatif de diplôme                              */}
          {/* ---------------------------------------------------------------- */}
          <section className="card">
            <h2 className="card-title">Justificatif de diplôme</h2>
            <p className="form-hint" style={{ marginBottom: "1rem" }}>
              Formats acceptés : PDF, JPEG, PNG. Taille maximale : {TAILLE_MAX_MO} Mo.
              {!estNouveauProfil && (
                <span> Le justificatif peut être mis à jour indépendamment du reste du formulaire.</span>
              )}
            </p>

            {justificatifExistant && (
              <div className="notice notice-success" style={{ marginBottom: "1rem" }}>
                <p>
                  <strong>Fichier actuel :</strong> {justificatifExistant}
                  {" "}— vous pouvez en uploader un nouveau ci-dessous pour le remplacer.
                </p>
              </div>
            )}

            <div className="form-field">
              <label htmlFor="justificatif">
                {justificatifExistant ? "Remplacer le justificatif" : "Uploader le justificatif"}
              </label>
              <div style={{ display: "flex", gap: "0.75rem", alignItems: "center", flexWrap: "wrap" }}>
                <input
                  id="justificatif"
                  type="file"
                  accept=".pdf,.jpg,.jpeg,.png"
                  onChange={choisirFichier}
                  disabled={uploadEnCours}
                  style={{ flex: 1, minWidth: "12rem" }}
                />
                {fichierSelectionne && (
                  <button
                    type="button"
                    className="btn btn-secondary btn-sm"
                    onClick={envoyerFichier}
                    disabled={uploadEnCours}
                  >
                    {uploadEnCours ? "Upload en cours…" : "Envoyer le fichier"}
                  </button>
                )}
              </div>

              {fichierSelectionne && !erreurFichier && (
                <span className="form-hint">
                  Fichier sélectionné : <strong>{fichierSelectionne.name}</strong>{" "}
                  ({(fichierSelectionne.size / 1024 / 1024).toFixed(2)} Mo)
                </span>
              )}

              {erreurFichier && (
                <span className="form-error" role="alert">{erreurFichier}</span>
              )}

              {uploadSucces && (
                <span className="form-hint" style={{ color: "var(--color-turquoise-strong)" }}>
                  ✓ Justificatif enregistré avec succès.
                </span>
              )}
            </div>
          </section>

          {erreurApi && (
            <div className="notice notice-error notice-wide" role="alert">
              <h2>Enregistrement impossible</h2>
              <p>{erreurApi}</p>
            </div>
          )}

          <div className="form-actions">
            {!estNouveauProfil && (
              <button type="button" className="btn btn-secondary"
                onClick={() => navigate("/chercheur")} disabled={envoi}>
                Annuler
              </button>
            )}
            <button className="btn btn-primary" type="submit" disabled={envoi}>
              {envoi ? "Enregistrement…" : estNouveauProfil ? "Créer mon profil" : "Enregistrer"}
            </button>
          </div>
        </form>
      </div>
    </>
  );
}

// ---------------------------------------------------------------------------
// Composant utilitaire — champ de formulaire
// ---------------------------------------------------------------------------
function Champ({ id, label, requis, aide, erreur, children }: {
  id: string;
  label: string;
  requis?: boolean;
  aide?: string;
  erreur?: string;
  children: React.ReactNode;
}) {
  return (
    <div className="form-field">
      <label htmlFor={id}>
        {label}{requis && <span aria-hidden="true"> *</span>}
      </label>
      {children}
      {aide && <span className="form-hint">{aide}</span>}
      {erreur && <span className="form-error" role="alert">{erreur}</span>}
    </div>
  );
}
