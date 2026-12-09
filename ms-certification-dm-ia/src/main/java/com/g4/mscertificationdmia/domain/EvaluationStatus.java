package com.g4.mscertificationdmia.domain;

/** PLANNED -> COMPLETED -> FINALIZED (manual); RUNNING -> COMPLETED | FAILED (automated, spec 4.2). */
public enum EvaluationStatus { PLANNED, RUNNING, COMPLETED, FAILED, FINALIZED }
