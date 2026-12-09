package com.g4.msmdpclinique.integration.kafka;

/**
 * A Topic C message S4 refuses for good: it goes to the dead-letter topic and is audited with {@code outcome=4}.
 * Only three cases exist (DPI_Reference.md §4.6): an unreadable message or one missing a required value
 * ({@link #INVALID_EVENT}), and an unknown prescription ({@link #PRESCRIPTION_NOT_FOUND}).
 */
public class DispensationRejected extends RuntimeException {

    public static final String INVALID_EVENT = "invalid_event";
    public static final String PRESCRIPTION_NOT_FOUND = "prescription_not_found";

    private final String reason;

    public DispensationRejected(String reason, String message) {
        super(message);
        this.reason = reason;
    }

    /** The audit {@code reason}. */
    public String reason() {
        return reason;
    }
}
