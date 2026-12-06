import { useEffect, useState } from "react";
import { citizenApi, type CitizenAlert, type CitizenPharmacy, type PharmacySearchParams, type SupportedLanguage } from "../api/citizenApi";

type AsyncState<T> = {
  data: T;
  loading: boolean;
  error: string | null;
  source: "api" | "fallback";
};

export function usePharmacies(params: PharmacySearchParams, fallback: CitizenPharmacy[]) {
  const [state, setState] = useState<AsyncState<CitizenPharmacy[]>>({ data: fallback, loading: true, error: null, source: "fallback" });

  useEffect(() => {
    let active = true;
    setState((current) => ({ ...current, loading: true, error: null }));

    citizenApi.getPharmacies(params)
      .then((data) => {
        if (!active) return;
        setState({ data: data.length > 0 ? data : fallback, loading: false, error: null, source: data.length > 0 ? "api" : "fallback" });
      })
      .catch((error: Error) => {
        if (!active) return;
        setState({ data: fallback, loading: false, error: error.message, source: "fallback" });
      });

    return () => { active = false; };
  }, [fallback, params]);

  return state;
}

export function useAlerts(language: SupportedLanguage, fallback: CitizenAlert[]) {
  const [state, setState] = useState<AsyncState<CitizenAlert[]>>({ data: fallback, loading: true, error: null, source: "fallback" });

  useEffect(() => {
    let active = true;
    setState((current) => ({ ...current, loading: true, error: null }));

    citizenApi.getAlerts(language)
      .then((data) => {
        if (!active) return;
        setState({ data: data.length > 0 ? data : fallback, loading: false, error: null, source: data.length > 0 ? "api" : "fallback" });
      })
      .catch((error: Error) => {
        if (!active) return;
        setState({ data: fallback, loading: false, error: error.message, source: "fallback" });
      });

    return () => { active = false; };
  }, [fallback, language]);

  return state;
}
