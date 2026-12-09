package com.g4.mscertificationdmia.domain;

import java.util.Map;
import java.util.Set;

public enum DossierStatus {
    DRAFT, SUBMITTED, UNDER_REVIEW, COMPLEMENT_REQUESTED, IN_EVALUATION, EVALUATED,
    CERTIFIED, REJECTED, WITHDRAWN, EXPIRED;

    private static final Map<DossierStatus, Set<DossierStatus>> ALLOWED = Map.of(
            DRAFT,                Set.of(SUBMITTED, WITHDRAWN),
            SUBMITTED,            Set.of(UNDER_REVIEW, WITHDRAWN),
            UNDER_REVIEW,         Set.of(COMPLEMENT_REQUESTED, IN_EVALUATION),
            COMPLEMENT_REQUESTED, Set.of(SUBMITTED, EXPIRED, WITHDRAWN),
            IN_EVALUATION,        Set.of(EVALUATED),
            EVALUATED,            Set.of(CERTIFIED, REJECTED));

    private static final Set<DossierStatus> TERMINAL = Set.of(CERTIFIED, REJECTED, WITHDRAWN, EXPIRED);

    public void requireTransitionTo(DossierStatus next) {
        if (!ALLOWED.getOrDefault(this, Set.of()).contains(next)) {
            throw new DossierStateException(this, next);
        }
    }

    public boolean isTerminal() { return TERMINAL.contains(this); }

    /** The researcher may edit documents only in these states (spec 5.2). */
    public boolean isEditable() { return this == DRAFT || this == COMPLEMENT_REQUESTED; }

    /** Final states: a dossier in one of them no longer counts as the "active" dossier of its AI. */
    public static Set<DossierStatus> terminalStatuses() { return TERMINAL; }
}
