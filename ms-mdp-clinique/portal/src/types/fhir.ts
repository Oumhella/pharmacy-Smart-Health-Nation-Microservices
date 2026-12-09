export interface FhirCoding {
  system?: string;
  code?: string;
  display?: string;
}

export interface FhirCodeableConcept {
  coding?: FhirCoding[];
  text?: string;
}

export interface FhirReference {
  reference?: string;
  display?: string;
}

export interface FhirQuantity {
  value?: number;
  unit?: string;
}

export interface FhirAttachment {
  contentType?: string;
  url?: string;
  title?: string;
}

export interface FhirPatient {
  resourceType: 'Patient';
  id: string;
  identifier?: Array<{ use?: string; system?: string; value?: string }>;
  active?: boolean;
  name?: Array<{ family?: string; given?: string[] }>;
  telecom?: Array<{ system?: string; value?: string }>;
  gender?: string;
  birthDate?: string;
  address?: Array<{ line?: string[]; city?: string }>;
}

export interface FhirOrganization {
  resourceType: 'Organization';
  id: string;
  identifier?: Array<{ system?: string; value?: string }>;
  name?: string;
  type?: FhirCodeableConcept[];
}

export interface FhirCondition {
  resourceType: 'Condition';
  id: string;
  category?: FhirCodeableConcept[];
  clinicalStatus?: FhirCodeableConcept;
  code?: FhirCodeableConcept;
  subject?: FhirReference;
  encounter?: FhirReference;
  onsetDateTime?: string;
}

export interface FhirAllergyIntolerance {
  resourceType: 'AllergyIntolerance';
  id: string;
  clinicalStatus?: FhirCodeableConcept;
  type?: string;
  criticality?: string;
  code?: FhirCodeableConcept;
  patient?: FhirReference;
  recordedDate?: string;
  reaction?: Array<{ manifestation?: FhirCodeableConcept[]; severity?: string }>;
}

export interface FhirEncounter {
  resourceType: 'Encounter';
  id: string;
  status?: string;
  class?: FhirCoding;
  type?: FhirCodeableConcept[];
  subject?: FhirReference;
  participant?: Array<{ individual?: FhirReference }>;
  period?: { start?: string; end?: string };
  reasonCode?: FhirCodeableConcept[];
  serviceProvider?: FhirReference;
}

export interface FhirObservation {
  resourceType: 'Observation';
  id: string;
  status?: string;
  category?: FhirCodeableConcept[];
  code?: FhirCodeableConcept;
  subject?: FhirReference;
  encounter?: FhirReference;
  effectiveDateTime?: string;
  valueQuantity?: FhirQuantity;
  valueString?: string;
}

export interface FhirProcedure {
  resourceType: 'Procedure';
  id: string;
  status?: string;
  code?: FhirCodeableConcept;
  subject?: FhirReference;
  encounter?: FhirReference;
  performedDateTime?: string;
  note?: Array<{ text?: string }>;
}

export interface FhirMedicationRequest {
  resourceType: 'MedicationRequest';
  id: string;
  status?: string;
  intent?: string;
  medicationCodeableConcept?: FhirCodeableConcept;
  subject?: FhirReference;
  encounter?: FhirReference;
  authoredOn?: string;
  requester?: FhirReference;
  dosageInstruction?: Array<{ text?: string }>;
}

export interface FhirMedicationDispense {
  resourceType: 'MedicationDispense';
  id: string;
  status?: string;
  medicationCodeableConcept?: FhirCodeableConcept;
  subject?: FhirReference;
  authorizingPrescription?: FhirReference[];
  performer?: Array<{ actor?: FhirReference }>;
  whenHandedOver?: string;
  quantity?: FhirQuantity;
  daysSupply?: FhirQuantity;
}

export interface FhirComposition {
  resourceType: 'Composition';
  id: string;
  status?: string;
  type?: FhirCodeableConcept;
  subject?: FhirReference;
  encounter?: FhirReference;
  date?: string;
  author?: FhirReference[];
  title?: string;
  section?: Array<{ title?: string; text?: { status?: string; div?: string } }>;
}

export interface FhirDocumentReference {
  resourceType: 'DocumentReference';
  id: string;
  status?: string;
  type?: FhirCodeableConcept;
  subject?: FhirReference;
  date?: string;
  description?: string;
  content?: Array<{ attachment?: FhirAttachment }>;
  context?: { encounter?: FhirReference[] };
}

export type FhirResource =
  | FhirPatient
  | FhirOrganization
  | FhirCondition
  | FhirAllergyIntolerance
  | FhirEncounter
  | FhirObservation
  | FhirProcedure
  | FhirMedicationRequest
  | FhirMedicationDispense
  | FhirComposition
  | FhirDocumentReference
  | { resourceType: string; id?: string };

export interface FhirBundle {
  resourceType: 'Bundle';
  type: string;
  total?: number;
  entry?: Array<{ resource: FhirResource }>;
}

export interface ConsentUpdateResponse {
  ins: string;
  granted: boolean;
  updated_at?: string;
  updated_by?: string;
}
