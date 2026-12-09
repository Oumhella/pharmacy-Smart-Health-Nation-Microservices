import { useCallback, useEffect, useState, type DependencyList } from "react";
import { ApiError } from "../api/client";

export type EtatApi<T> =
  | { statut: "chargement" }
  | { statut: "erreur"; erreur: ApiError | Error }
  | { statut: "ok"; donnees: T };

/**
 * Charge une donnée au montage (et quand les dépendances changent).
 * Ignore les réponses arrivées après un nouveau chargement ou le démontage.
 */
export function useApi<T>(charger: () => Promise<T>, deps: DependencyList) {
  const [etat, setEtat] = useState<EtatApi<T>>({ statut: "chargement" });
  const [version, setVersion] = useState(0);

  // eslint-disable-next-line react-hooks/exhaustive-deps
  const chargerMemo = useCallback(charger, deps);

  useEffect(() => {
    let actif = true;
    setEtat({ statut: "chargement" });
    chargerMemo()
      .then((donnees) => actif && setEtat({ statut: "ok", donnees }))
      .catch((erreur: unknown) =>
        actif && setEtat({ statut: "erreur", erreur: erreur instanceof Error ? erreur : new Error(String(erreur)) }),
      );
    return () => {
      actif = false;
    };
  }, [chargerMemo, version]);

  const recharger = useCallback(() => setVersion((v) => v + 1), []);
  return { etat, recharger };
}
