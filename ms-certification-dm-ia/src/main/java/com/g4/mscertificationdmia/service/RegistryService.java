package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.persistence.RegistryEntryRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Public registry (spec 7.2): read-only, no token, minimal fields, paginated. Lists certified and suspended AIs. */
@Service
public class RegistryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final RegistryEntryRepository registry;

    public RegistryService(RegistryEntryRepository registry) {
        this.registry = registry;
    }

    @Transactional(readOnly = true)
    public Page<RegistryEntry> search(String q, RegistryStatus status, RiskClass riskClass, int page, int size) {
        Specification<RegistryEntry> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (q != null && !q.isBlank()) {
                String like = "%" + escape(q.trim().toLowerCase(Locale.ROOT)) + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("aiName")), like, '\\'),
                        cb.like(cb.lower(root.get("organization")), like, '\\'),
                        cb.like(cb.lower(root.get("aiId")), like, '\\'),
                        cb.like(cb.lower(root.get("certificateNumber")), like, '\\')));
            }
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (riskClass != null) p.add(cb.equal(root.get("riskClass"), riskClass));
            return cb.and(p.toArray(Predicate[]::new));
        };
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return registry.findAll(spec, PageRequest.of(Math.max(page, 0), safeSize,
                Sort.by(Sort.Direction.ASC, "aiName").and(Sort.by("aiId"))));
    }

    @Transactional(readOnly = true)
    public RegistryEntry get(String aiId) {
        return registry.findByAiId(aiId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This AI is not in the registry."));
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
