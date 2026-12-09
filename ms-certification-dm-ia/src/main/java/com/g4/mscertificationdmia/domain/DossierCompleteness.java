package com.g4.mscertificationdmia.domain;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/** Mandatory documents before submission (spec open point 9, default values). */
public final class DossierCompleteness {

    private DossierCompleteness() {}

    public static Set<DocType> required(RiskClass riskClass) {
        EnumSet<DocType> required = EnumSet.of(DocType.TECHNICAL_DOC, DocType.INTERNAL_TEST_RESULTS);
        if (riskClass == RiskClass.HIGH) required.add(DocType.SECURITY_AUDIT);
        return required;
    }

    public static Set<DocType> missing(RiskClass riskClass, Collection<DocType> present) {
        EnumSet<DocType> missing = EnumSet.copyOf(required(riskClass));
        missing.removeAll(present);
        return missing;
    }
}
