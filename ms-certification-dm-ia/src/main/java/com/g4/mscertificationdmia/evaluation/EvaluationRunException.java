package com.g4.mscertificationdmia.evaluation;

/**
 * An automated evaluation run failed. The message is stored in evaluation.error_message and shown to the
 * evaluator, so it must never contain test-set data, predictions, URLs with credentials or API keys.
 */
public class EvaluationRunException extends RuntimeException {

    public EvaluationRunException(String safeMessage) {
        super(safeMessage);
    }
}
