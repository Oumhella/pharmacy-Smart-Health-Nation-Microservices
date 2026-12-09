export interface ErrorEnvelope {
  timestamp?: string;
  status: number;
  error?: string;
  code: string;
  message: string;
  path?: string;
  correlationId?: string;
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly correlationId?: string;
  readonly path?: string;

  constructor(envelope: ErrorEnvelope) {
    super(envelope.message);
    this.name = 'ApiError';
    this.status = envelope.status;
    this.code = envelope.code;
    this.correlationId = envelope.correlationId;
    this.path = envelope.path;
  }
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  token?: string | null;
  headers?: Record<string, string>;
  signal?: AbortSignal;
}

function newCorrelationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `ui-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
}

function buildHeaders(options: RequestOptions): Headers {
  const headers = new Headers(options.headers);
  headers.set('X-Correlation-Id', newCorrelationId());
  if (options.token) {
    headers.set('Authorization', `Bearer ${options.token}`);
  }
  if (options.body !== undefined && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  return headers;
}

async function parseError(response: Response): Promise<ApiError> {
  const headerCorr = response.headers.get('X-Correlation-Id') ?? undefined;
  try {
    const data = (await response.json()) as Partial<ErrorEnvelope>;
    return new ApiError({
      status: data.status ?? response.status,
      error: data.error ?? response.statusText,
      code: data.code ?? `HTTP_${response.status}`,
      message: data.message ?? (response.statusText || 'Request failed.'),
      path: data.path,
      correlationId: data.correlationId ?? headerCorr,
      timestamp: data.timestamp,
    });
  } catch {
    return new ApiError({
      status: response.status,
      error: response.statusText,
      code: `HTTP_${response.status}`,
      message: response.statusText || `HTTP ${response.status}`,
      correlationId: headerCorr,
    });
  }
}

export async function apiRequest<T>(url: string, options: RequestOptions = {}): Promise<T> {
  const body =
    options.body === undefined
      ? undefined
      : options.body instanceof FormData
        ? options.body
        : JSON.stringify(options.body);

  const response = await fetch(url, {
    method: options.method ?? 'GET',
    headers: buildHeaders(options),
    body,
    signal: options.signal,
  });

  if (!response.ok) {
    throw await parseError(response);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export async function apiBlob(url: string, options: RequestOptions = {}): Promise<{ blob: Blob; fileName?: string }> {
  const response = await fetch(url, {
    method: options.method ?? 'GET',
    headers: buildHeaders(options),
    signal: options.signal,
  });
  if (!response.ok) {
    throw await parseError(response);
  }
  const disposition = response.headers.get('Content-Disposition') ?? '';
  const match = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(disposition);
  return {
    blob: await response.blob(),
    fileName: match ? decodeURIComponent(match[1]) : undefined,
  };
}
