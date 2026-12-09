import { getToken } from "../auth/token";

const BASE_URL = `${import.meta.env.VITE_API_BASE_URL ?? ""}/api/v1/recherche`;

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

/** Appel HTTP vers ms-recherche avec le jeton Bearer. */
export async function apiFetch<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getToken();
  const response = await fetch(`${BASE_URL}${path}`, {
    ...init,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...init.headers,
    },
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new ApiError(response.status, body?.message ?? response.statusText);
  }
  return (response.status === 204 ? undefined : await response.json()) as T;
}
