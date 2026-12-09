import { useState, type FormEvent } from "react";
import { ApiError } from "../../api/client";
import {
  getAuthorizedExtraction,
  type ExtractionResult,
} from "../../api/cohortes";

function errorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 404) return "Projet introuvable ou accès non autorisé.";
    if (error.status === 409) return "Le projet doit être accepté pour consulter l’extraction.";
    return error.message || `Erreur API (${error.status}).`;
  }
  return "Impossible de consulter l’extraction. Réessayez.";
}

export default function ExtractionPage() {
  const [projectIdInput, setProjectIdInput] = useState("");
  const [error, setError] = useState("");
  const [result, setResult] = useState<ExtractionResult | null>(null);
  const [state, setState] = useState<
    "idle" | "loading" | "ready" | "error"
  >("idle");

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const projectId = Number(projectIdInput);
    if (!Number.isSafeInteger(projectId) || projectId <= 0) return;

    setResult(null);
    setError("");
    setState("loading");
    try {
      setResult(await getAuthorizedExtraction(projectId));
      setState("ready");
    } catch (cause) {
      setError(errorMessage(cause));
      setState("error");
    }
  }

  return (
    <section className="p3-page">
      <header className="p3-page-header">
        <p className="p3-eyebrow">Espace Chercheur</p>
        <h2>Extraction de données</h2>
        <p>
          Consultez les résultats autorisés d’un projet accepté. Les
          restrictions de confidentialité sont appliquées par le serveur.
        </p>
      </header>

      <form className="p3-toolbar p3-project-form" onSubmit={handleSubmit}>
        <label htmlFor="extract-project">Identifiant du projet accepté</label>
        <input
          id="extract-project"
          type="number"
          min="1"
          step="1"
          value={projectIdInput}
          onChange={(event) => setProjectIdInput(event.target.value)}
          placeholder="Saisissez l’identifiant du projet"
          required
        />
        <button
          className="p3-button"
          type="submit"
          disabled={
            state === "loading" ||
            !Number.isSafeInteger(Number(projectIdInput)) ||
            Number(projectIdInput) <= 0
          }
        >
          {state === "loading" ? "Vérification…" : "Consulter l’extraction"}
        </button>
      </form>
      <p className="p3-muted">
        Le contrat GET prévu permet de consulter une extraction autorisée, mais
        ne définit pas encore la création d’une demande persistante ni son suivi.
      </p>

      {state === "idle" && (
        <div className="p3-feedback p3-guidance" role="status">
          <span className="p3-guidance-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24">
              <path d="M12 8v.01M12 11v5m9-4a9 9 0 1 1-18 0 9 9 0 0 1 18 0Z" />
            </svg>
          </span>
          <div>
            <strong>Consultez les résultats autorisés</strong>
            <p>
              Entrez l’identifiant d’un projet accepté pour vérifier vos droits
              et afficher les résultats disponibles.
            </p>
          </div>
        </div>
      )}
      {state === "loading" && (
        <p className="p3-feedback" role="status">
          Vérification des droits et de la disponibilité de l’extraction…
        </p>
      )}
      {state === "error" && (
        <div className="p3-feedback p3-error" role="alert">
          <strong>Extraction indisponible</strong>
          <p>{error}</p>
        </div>
      )}

      {state === "ready" && result && (
        <section className="p3-panel" aria-live="polite">
          <div className="p3-panel-heading">
            <div>
              <p className="p3-eyebrow">Résultat du projet #{result.projectId}</p>
              <h3>État : {result.status}</h3>
            </div>
            {result.authorizedRecordCount !== null && (
              <div className="p3-result-count">
                <span>Effectif autorisé</span>
                <strong>
                  {result.authorizedRecordCount < 10
                    ? "Masqué (< 10)"
                    : new Intl.NumberFormat("fr-MA").format(
                        result.authorizedRecordCount,
                      )}
                </strong>
              </div>
            )}
          </div>

          {result.generatedAt && (
            <p className="p3-muted">
              Généré le{" "}
              {new Intl.DateTimeFormat("fr-MA", {
                dateStyle: "medium",
                timeStyle: "short",
              }).format(new Date(result.generatedAt))}
            </p>
          )}

          <h4>Résultats agrégés autorisés</h4>
          {result.aggregates.length === 0 ? (
            <p className="p3-empty">Aucun résultat agrégé n’est disponible.</p>
          ) : (
            <dl className="p3-indicator-list">
              {result.aggregates.map((item) => (
                <div key={item.label}>
                  <dt>{item.label}</dt>
                  <dd>
                    {item.value === null || item.value < 10
                      ? "Masqué (< 10)"
                      : new Intl.NumberFormat("fr-MA").format(item.value)}
                    {item.unit ? ` ${item.unit}` : ""}
                  </dd>
                </div>
              ))}
            </dl>
          )}

          <h4>Restrictions appliquées</h4>
          {result.restrictions.length === 0 ? (
            <p className="p3-empty">
              Aucune restriction supplémentaire renvoyée par le serveur.
            </p>
          ) : (
            <ul className="p3-restrictions">
              {result.restrictions.map((restriction) => (
                <li key={restriction}>{restriction}</li>
              ))}
            </ul>
          )}
        </section>
      )}
    </section>
  );
}
