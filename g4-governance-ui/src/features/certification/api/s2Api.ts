import { apiBlob, apiRequest } from '../../../shared/api/httpClient';
import type {
  ComplementRequestItem,
  DecisionItem,
  DecisionOutcome,
  DocType,
  DocumentItem,
  DossierDetail,
  DossierResponse,
  DossierStatus,
  DossierSummary,
  EvaluationItem,
  EvaluationMode,
  EvaluationReport,
  IndicatorsResponse,
  ManualResultsPayload,
  PageResponse,
  PredictionEndpointView,
  RegistryItem,
  RegistryStatus,
  ResolutionOutcome,
  RiskClass,
  SuspensionCaseItem,
  SuspensionStatus,
  TestSetItem,
} from '../types';

const BASE = '/api/v1/certification';

function buildQuery(params: Record<string, string | number | undefined | null>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') {
      search.set(key, String(value));
    }
  }
  const qs = search.toString();
  return qs ? `?${qs}` : '';
}

export interface RegistrySearchParams {
  q?: string;
  status?: RegistryStatus | '';
  riskClass?: RiskClass | '';
  page?: number;
  size?: number;
}

export interface DossierListParams {
  status?: DossierStatus | '';
  riskClass?: RiskClass | '';
  assignedTo?: string;
  page?: number;
  size?: number;
}

export interface UploadTestSetPayload {
  file: File;
  name: string;
  description?: string;
  taskType: string;
  recordCount: number;
  subgroupAttributes?: string[];
}

export interface SuspensionListParams {
  status?: SuspensionStatus | '';
  page?: number;
  size?: number;
}

export const s2Api = {
  // ---- Phase 1: Public Registry ----
  searchPublicRegistry(params: RegistrySearchParams = {}): Promise<PageResponse<RegistryItem>> {
    const qs = buildQuery({
      q: params.q?.trim(),
      status: params.status || undefined,
      riskClass: params.riskClass || undefined,
      page: params.page ?? 0,
      size: params.size ?? 20,
    });
    return apiRequest<PageResponse<RegistryItem>>(`${BASE}/public/registry${qs}`);
  },

  getPublicRegistryEntry(aiId: string): Promise<RegistryItem> {
    return apiRequest<RegistryItem>(`${BASE}/public/registry/${encodeURIComponent(aiId)}`);
  },

  // ---- Phase 2: Researcher Dossiers & Documents ----
  openDossier(aiId: string, token: string): Promise<DossierResponse> {
    return apiRequest<DossierResponse>(`${BASE}/dossiers`, {
      method: 'POST',
      token,
      body: { aiId: aiId.trim() },
    });
  },

  listMyDossiers(token: string, page = 0, size = 20): Promise<PageResponse<DossierSummary>> {
    const qs = buildQuery({ page, size });
    return apiRequest<PageResponse<DossierSummary>>(`${BASE}/dossiers/mine${qs}`, { token });
  },

  getDossierDetail(id: string, token: string): Promise<DossierDetail> {
    return apiRequest<DossierDetail>(`${BASE}/dossiers/${encodeURIComponent(id)}`, { token });
  },

  uploadDocument(id: string, file: File, docType: DocType, token: string): Promise<DocumentItem> {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('docType', docType);
    return apiRequest<DocumentItem>(`${BASE}/dossiers/${encodeURIComponent(id)}/documents`, {
      method: 'POST',
      token,
      body: formData,
    });
  },

  downloadDocument(id: string, docId: string, token: string): Promise<{ blob: Blob; fileName?: string }> {
    return apiBlob(`${BASE}/dossiers/${encodeURIComponent(id)}/documents/${encodeURIComponent(docId)}/content`, {
      token,
    });
  },

  deleteDocument(id: string, docId: string, token: string): Promise<void> {
    return apiRequest<void>(`${BASE}/dossiers/${encodeURIComponent(id)}/documents/${encodeURIComponent(docId)}`, {
      method: 'DELETE',
      token,
    });
  },

  submitDossier(id: string, token: string, message?: string): Promise<DossierResponse> {
    const trimmed = message?.trim();
    return apiRequest<DossierResponse>(`${BASE}/dossiers/${encodeURIComponent(id)}/submit`, {
      method: 'POST',
      token,
      body: trimmed ? { message: trimmed } : {},
    });
  },

  withdrawDossier(id: string, token: string): Promise<DossierResponse> {
    return apiRequest<DossierResponse>(`${BASE}/dossiers/${encodeURIComponent(id)}/withdraw`, {
      method: 'POST',
      token,
    });
  },

  registerPredictionEndpoint(
    id: string,
    payload: { url: string; apiKey?: string },
    token: string,
  ): Promise<PredictionEndpointView> {
    return apiRequest<PredictionEndpointView>(`${BASE}/dossiers/${encodeURIComponent(id)}/prediction-endpoint`, {
      method: 'PUT',
      token,
      body: {
        url: payload.url.trim(),
        ...(payload.apiKey?.trim() ? { apiKey: payload.apiKey.trim() } : {}),
      },
    });
  },

  // ---- Phase 3: Evaluator Review, Test Sets & Evaluation ----
  listStaffDossiers(params: DossierListParams, token: string): Promise<PageResponse<DossierSummary>> {
    const qs = buildQuery({
      status: params.status || undefined,
      riskClass: params.riskClass || undefined,
      assignedTo: params.assignedTo?.trim() || undefined,
      page: params.page ?? 0,
      size: params.size ?? 20,
    });
    return apiRequest<PageResponse<DossierSummary>>(`${BASE}/dossiers${qs}`, { token });
  },

  claimDossier(id: string, token: string): Promise<DossierResponse> {
    return apiRequest<DossierResponse>(`${BASE}/dossiers/${encodeURIComponent(id)}/claim`, {
      method: 'POST',
      token,
    });
  },

  requestComplement(id: string, message: string, token: string): Promise<ComplementRequestItem> {
    return apiRequest<ComplementRequestItem>(`${BASE}/dossiers/${encodeURIComponent(id)}/complements`, {
      method: 'POST',
      token,
      body: { message: message.trim() },
    });
  },

  acceptDossier(id: string, token: string): Promise<DossierResponse> {
    return apiRequest<DossierResponse>(`${BASE}/dossiers/${encodeURIComponent(id)}/accept`, {
      method: 'POST',
      token,
    });
  },

  listTestSets(activeOnly: boolean, token: string): Promise<TestSetItem[]> {
    const qs = buildQuery({ activeOnly: activeOnly ? 'true' : 'false' });
    return apiRequest<TestSetItem[]>(`${BASE}/test-sets${qs}`, { token });
  },

  uploadTestSet(payload: UploadTestSetPayload, token: string): Promise<TestSetItem> {
    const formData = new FormData();
    formData.append('file', payload.file);
    formData.append('name', payload.name.trim());
    if (payload.description?.trim()) {
      formData.append('description', payload.description.trim());
    }
    formData.append('taskType', payload.taskType.trim());
    formData.append('recordCount', String(payload.recordCount));
    for (const attr of payload.subgroupAttributes ?? []) {
      const trimmed = attr.trim();
      if (trimmed) {
        formData.append('subgroupAttributes', trimmed);
      }
    }
    return apiRequest<TestSetItem>(`${BASE}/test-sets`, {
      method: 'POST',
      token,
      body: formData,
    });
  },

  retireTestSet(id: string, token: string): Promise<TestSetItem> {
    return apiRequest<TestSetItem>(`${BASE}/test-sets/${encodeURIComponent(id)}/retire`, {
      method: 'POST',
      token,
    });
  },

  listDossierEvaluations(dossierId: string, token: string): Promise<EvaluationItem[]> {
    return apiRequest<EvaluationItem[]>(`${BASE}/dossiers/${encodeURIComponent(dossierId)}/evaluations`, {
      token,
    });
  },

  createEvaluation(
    dossierId: string,
    payload: { mode: EvaluationMode; testSetId: string },
    token: string,
  ): Promise<EvaluationItem> {
    return apiRequest<EvaluationItem>(`${BASE}/dossiers/${encodeURIComponent(dossierId)}/evaluations`, {
      method: 'POST',
      token,
      body: payload,
    });
  },

  enterManualResults(evalId: string, payload: ManualResultsPayload, token: string): Promise<EvaluationItem> {
    return apiRequest<EvaluationItem>(`${BASE}/evaluations/${encodeURIComponent(evalId)}/results`, {
      method: 'PUT',
      token,
      body: payload,
    });
  },

  finalizeEvaluation(evalId: string, token: string): Promise<EvaluationItem> {
    return apiRequest<EvaluationItem>(`${BASE}/evaluations/${encodeURIComponent(evalId)}/finalize`, {
      method: 'POST',
      token,
    });
  },

  retryEvaluation(evalId: string, token: string): Promise<EvaluationItem> {
    return apiRequest<EvaluationItem>(`${BASE}/evaluations/${encodeURIComponent(evalId)}/retry`, {
      method: 'POST',
      token,
    });
  },

  getEvaluationReport(evalId: string, token: string): Promise<EvaluationReport> {
    return apiRequest<EvaluationReport>(`${BASE}/evaluations/${encodeURIComponent(evalId)}/report`, {
      token,
    });
  },

  // ---- Phase 4: Committee Decisions, Suspensions (M2/S3), Recertification & Indicators ----
  submitCommitteeDecision(
    dossierId: string,
    payload: { outcome: DecisionOutcome; justification: string },
    token: string,
  ): Promise<DecisionItem> {
    return apiRequest<DecisionItem>(`${BASE}/dossiers/${encodeURIComponent(dossierId)}/decision`, {
      method: 'POST',
      token,
      body: {
        outcome: payload.outcome,
        justification: payload.justification.trim(),
      },
    });
  },

  listDossierDecisions(dossierId: string, token: string): Promise<DecisionItem[]> {
    return apiRequest<DecisionItem[]>(`${BASE}/dossiers/${encodeURIComponent(dossierId)}/decisions`, {
      token,
    });
  },

  listSuspensionCases(
    params: SuspensionListParams,
    token: string,
  ): Promise<PageResponse<SuspensionCaseItem>> {
    const qs = buildQuery({
      status: params.status || undefined,
      page: params.page ?? 0,
      size: params.size ?? 20,
    });
    return apiRequest<PageResponse<SuspensionCaseItem>>(`${BASE}/suspension-cases${qs}`, { token });
  },

  getSuspensionCase(id: string, token: string): Promise<SuspensionCaseItem> {
    return apiRequest<SuspensionCaseItem>(`${BASE}/suspension-cases/${encodeURIComponent(id)}`, { token });
  },

  resolveSuspensionCase(
    id: string,
    payload: { outcome: ResolutionOutcome; justification: string },
    token: string,
  ): Promise<SuspensionCaseItem> {
    return apiRequest<SuspensionCaseItem>(`${BASE}/suspension-cases/${encodeURIComponent(id)}/resolution`, {
      method: 'POST',
      token,
      body: {
        outcome: payload.outcome,
        justification: payload.justification.trim(),
      },
    });
  },

  retrySuspensionS3Deliveries(id: string, token: string): Promise<{ requeued: number }> {
    return apiRequest<{ requeued: number }>(
      `${BASE}/suspension-cases/${encodeURIComponent(id)}/s3-deliveries/retry`,
      {
        method: 'POST',
        token,
      },
    );
  },

  startRecertification(aiId: string, token: string): Promise<DossierResponse> {
    return apiRequest<DossierResponse>(`${BASE}/registry/${encodeURIComponent(aiId)}/recertification`, {
      method: 'POST',
      token,
    });
  },

  getIndicators(token: string): Promise<IndicatorsResponse> {
    return apiRequest<IndicatorsResponse>(`${BASE}/indicators`, { token });
  },
};
