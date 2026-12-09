export type RiskClass = 'LOW' | 'MEDIUM' | 'HIGH';

export type RegistryStatus = 'CERTIFIED' | 'SUSPENDED';

export type DossierType = 'INITIAL' | 'RECERTIFICATION';

export type DossierStatus =
  | 'DRAFT'
  | 'SUBMITTED'
  | 'UNDER_REVIEW'
  | 'COMPLEMENT_REQUESTED'
  | 'IN_EVALUATION'
  | 'EVALUATED'
  | 'CERTIFIED'
  | 'REJECTED'
  | 'WITHDRAWN'
  | 'EXPIRED';

export type DocType =
  | 'TECHNICAL_DOC'
  | 'INTERNAL_TEST_RESULTS'
  | 'SECURITY_AUDIT'
  | 'OTHER';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
}

export interface RegistryItem {
  aiId: string;
  certificateNumber: string;
  name: string;
  version: string;
  organization: string;
  riskClass: RiskClass;
  status: RegistryStatus;
  certifiedAt: string | null;
  nextRecertificationAt: string | null;
  suspendedAt: string | null;
}

export interface DossierResponse {
  id: string;
  type: DossierType;
  status: DossierStatus;
  aiId: string;
  aiVersion: string;
  riskClass: RiskClass;
  aiName: string;
  organization: string;
  publicSector: boolean;
  certificationRequired: boolean;
  openedAt: string;
  version: number;
}

export interface DossierSummary {
  id: string;
  type: DossierType;
  status: DossierStatus;
  aiId: string;
  aiName: string;
  organization: string;
  riskClass: RiskClass;
  openedAt: string;
  submittedAt: string | null;
  updatedAt: string;
  assignedEvaluatorUid: string | null;
}

export interface DocumentItem {
  id: string;
  docType: DocType;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  sha256: string;
  uploadedAt: string;
}

export interface ComplementRequestItem {
  id: string;
  dossierId: string;
  message: string;
  round: number;
  requestedAt: string;
  dueAt: string;
  answeredAt: string | null;
}

export interface HistoryEntry {
  at: string;
  action: string;
  from: string | null;
  to: string | null;
}

export interface DecisionItem {
  id: string;
  kind: string;
  outcome: string;
  versionNo: number;
  justification: string;
  decidedAt: string;
  decidedBy: string | null;
  registryEntryId: string | null;
  certificateNumber: string | null;
  registryStatus: RegistryStatus | null;
  nextRecertificationAt: string | null;
}

export interface DossierDetail {
  id: string;
  type: DossierType;
  status: DossierStatus;
  aiId: string;
  aiVersion: string;
  riskClass: RiskClass;
  aiName: string;
  organization: string;
  publicSector: boolean;
  certificationRequired: boolean;
  openedAt: string;
  submittedAt: string | null;
  closedAt: string | null;
  updatedAt: string;
  assignedEvaluatorUid: string | null;
  complementRound: number;
  version: number;
  previousDossierId: string | null;
  predictionEndpointUrl: string | null;
  documents: DocumentItem[];
  complementRequests: ComplementRequestItem[];
  history: HistoryEntry[];
  decisions: DecisionItem[];
}

export interface PredictionEndpointView {
  dossierId: string;
  url: string;
  apiKeyConfigured: boolean;
  registeredAt: string;
}

export type EvaluationMode = 'MANUAL' | 'AUTOMATED';

export type EvaluationStatus = 'PLANNED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'FINALIZED';

export interface TestSetItem {
  id: string;
  name: string;
  description: string | null;
  taskType: string;
  recordCount: number;
  subgroupAttributes: string[];
  sha256: string;
  createdAt: string;
  retiredAt: string | null;
}

export interface ThresholdCheck {
  criterion: string;
  threshold: number;
  value: number | null;
  passed: boolean;
}

export interface EvaluationItem {
  id: string;
  dossierId: string;
  testSetId: string;
  mode: EvaluationMode;
  status: EvaluationStatus;
  riskClass: RiskClass | null;
  startedAt: string;
  completedAt: string | null;
  finalizedAt: string | null;
  metrics: Record<string, unknown> | null;
  bias: Record<string, unknown> | null;
  robustness: Record<string, unknown> | null;
  notes: string | null;
  errorMessage: string | null;
  thresholdChecks: ThresholdCheck[] | null;
  allThresholdsMet: boolean | null;
}

export interface ManualResultsPayload {
  metrics: {
    accuracy?: number;
    sensitivity: number;
    specificity: number;
    f1?: number;
  };
  bias: {
    attribute: string;
    groups: Record<string, Record<string, number>>;
    maxGap: number;
  };
  robustness: {
    perturbation: string;
    accuracy?: number;
    drop: number;
  };
  notes?: string;
}

export interface EvaluationReport {
  evaluationId: string;
  dossierId: string;
  dossierType: DossierType;
  aiId: string;
  aiName: string;
  aiVersion: string;
  organization: string;
  riskClass: RiskClass;
  mode: EvaluationMode;
  testSet: {
    id: string;
    name: string;
    taskType: string;
    recordCount: number;
    sha256: string;
  };
  metrics: Record<string, unknown>;
  bias: Record<string, unknown>;
  robustness: Record<string, unknown>;
  notes?: string;
  thresholdChecks: ThresholdCheck[];
  allThresholdsMet: boolean;
  startedAt: string;
  completedAt: string | null;
  finalizedBy: string;
  finalizedAt: string;
  note: string;
}

export type DecisionOutcome = 'CERTIFIED' | 'REJECTED';

export type SuspensionStatus = 'OPEN' | 'CONFIRMED' | 'MAINTAINED';

export type ResolutionOutcome = 'CONFIRMED' | 'MAINTAINED';

export interface S3DeliveryItem {
  decision: string;
  status: string;
  attempts: number;
  nextAttemptAt: string | null;
  lastError: string | null;
  acknowledgedAt: string | null;
}

export interface SuspensionCaseItem {
  id: string;
  referenceS2: string;
  status: SuspensionStatus;
  incidentId: string;
  aiId: string;
  certificateNumber: string | null;
  severity: string | null;
  summary: string | null;
  establishmentId: string | null;
  riskClassFromS3: string | null;
  qualifiedAt: string | null;
  receivedAt: string;
  receivedFrom: string | null;
  alreadySuspended: boolean;
  resolvedAt: string | null;
  resolvedBy: string | null;
  decisionId: string | null;
  registryStatus: RegistryStatus | null;
  s3Deliveries: S3DeliveryItem[] | null;
}

export interface IndicatorsResponse {
  averageProcessingDays: number | null;
  averageProcessingDaysExcludingComplements: number | null;
  decidedDossiers: number;
  dossiersByStatus: Record<string, number>;
  certifiedCount: number;
  suspendedCount: number;
  publicSectorCertifiedCount: number;
  suspensionCases: {
    open: number;
    resolved: number;
    resolvedWithin30Days: number;
    averageReviewDays?: number;
  };
  evaluations: {
    running: number;
    failed: number;
  };
  s3Deliveries: {
    pending: number;
    failed: number;
  };
  asOf: string;
}

export const DOC_TYPE_LABELS: Record<DocType, string> = {
  TECHNICAL_DOC: 'Documentation technique',
  INTERNAL_TEST_RESULTS: 'Résultats de tests internes',
  SECURITY_AUDIT: 'Audit de sécurité',
  OTHER: 'Autre pièce justificative',
};

export function requiredDocTypesForRisk(riskClass: RiskClass): DocType[] {
  const base: DocType[] = ['TECHNICAL_DOC', 'INTERNAL_TEST_RESULTS'];
  if (riskClass === 'HIGH') {
    base.push('SECURITY_AUDIT');
  }
  return base;
}
