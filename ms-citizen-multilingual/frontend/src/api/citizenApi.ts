export type SupportedLanguage = "fr" | "ar" | "darija" | "zgh";

export type CitizenPharmacy = {
  pharmacy_id: string;
  name: string;
  address: string;
  province_code: string;
  latitude?: number | null;
  longitude?: number | null;
  is_on_duty: boolean;
  availability_last_updated_at?: string | null;
};

export type CitizenMedication = {
  medication_id: string;
  display_name: string;
  active_ingredient?: string | null;
  form?: string | null;
  prescription_required?: boolean | null;
};

export type CitizenAlert = {
  alert_id: string;
  title: string;
  message: string;
  language: SupportedLanguage;
  province_code?: string | null;
  severity: string;
  published_at: string;
};

export type PharmacySearchParams = {
  provinceCode?: string;
  medicationId?: string;
  onDuty?: boolean;
};

class CitizenApiError extends Error {
  constructor(public readonly status: number, message: string) {
    super(message);
    this.name = "CitizenApiError";
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    headers: { Accept: "application/json", ...(init?.headers ?? {}) },
  });

  if (!response.ok) {
    throw new CitizenApiError(response.status, `Citizen API returned ${response.status}`);
  }

  return response.json() as Promise<T>;
}

function withQuery(path: string, params: Record<string, string | boolean | undefined>) {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== "") query.set(key, String(value));
  });
  const suffix = query.toString();
  return suffix ? `${path}?${suffix}` : path;
}

export const citizenApi = {
  getPharmacies(params: PharmacySearchParams = {}) {
    return request<CitizenPharmacy[]>(withQuery("/api/v1/citizen/pharmacies", {
      province_code: params.provinceCode,
      medication_id: params.medicationId,
      on_duty: params.onDuty || undefined,
    }));
  },

  searchMedications(query: string) {
    return request<CitizenMedication[]>(withQuery("/api/v1/citizen/medications", { query }));
  },

  getAlerts(language?: SupportedLanguage, provinceCode?: string) {
    return request<CitizenAlert[]>(withQuery("/api/v1/citizen/alerts", {
      language,
      province_code: provinceCode,
    }));
  },

  chat(message: string, language: SupportedLanguage) {
    return request<{ message: string; provider: string; grounded: boolean; sources: { document_id: string; title: string; chunk_index: number }[] }>(
      "/api/v1/citizen/assistant/chat",
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ message, language }),
      },
    );
  },
};

export { CitizenApiError };

