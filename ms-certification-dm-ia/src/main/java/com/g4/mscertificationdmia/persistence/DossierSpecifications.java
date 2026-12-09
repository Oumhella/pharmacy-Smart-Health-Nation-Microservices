package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class DossierSpecifications {

    private DossierSpecifications() {}

    /** Every filter is optional; null means "no restriction". */
    public static Specification<CertificationDossier> filter(DossierStatus status, RiskClass riskClass,
                                                             String assignedTo) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (riskClass != null) predicates.add(cb.equal(root.get("riskClassSnapshot"), riskClass));
            if (assignedTo != null && !assignedTo.isBlank()) {
                predicates.add(cb.equal(root.get("assignedEvaluatorUid"), assignedTo));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
