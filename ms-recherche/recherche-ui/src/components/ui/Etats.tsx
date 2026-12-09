import type { ReactNode } from "react";
import { ApiError } from "../../api/client";

/** Message pendant un chargement. */
export function Chargement({ message = "Chargement…" }: { message?: string }) {
  return (
    <p className="status-message" role="status">
      <span className="spinner" aria-hidden="true" />
      {message}
    </p>
  );
}

function messageErreur(erreur: Error): { titre: string; texte: string } {
  if (erreur instanceof ApiError) {
    switch (erreur.status) {
      case 401:
        return { titre: "Connexion requise", texte: "Votre session a expiré. Veuillez vous reconnecter." };
      case 403:
        return { titre: "Accès refusé", texte: "Votre rôle ne permet pas d'accéder à cette ressource." };
      case 404:
        return { titre: "Introuvable", texte: erreur.message };
      default:
        return { titre: "Une erreur est survenue", texte: erreur.message };
    }
  }
  return { titre: "Service indisponible", texte: "Le service ne répond pas. Réessayez dans un instant." };
}

/** Encadré d'erreur, avec bouton « Réessayer » facultatif. */
export function ErreurNotice({ erreur, onReessayer }: { erreur: Error; onReessayer?: () => void }) {
  const { titre, texte } = messageErreur(erreur);
  return (
    <div className="notice notice-error" role="alert">
      <h2>{titre}</h2>
      <p>{texte}</p>
      {onReessayer && (
        <button className="btn btn-secondary notice-action" type="button" onClick={onReessayer}>
          Réessayer
        </button>
      )}
    </div>
  );
}

/** Encadré quand une liste est vide. */
export function Vide({ titre, children }: { titre: string; children?: ReactNode }) {
  return (
    <div className="notice notice-empty" role="status">
      <h2>{titre}</h2>
      {children && <p>{children}</p>}
    </div>
  );
}
