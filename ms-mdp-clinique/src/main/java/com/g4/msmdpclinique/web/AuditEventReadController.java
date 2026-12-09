package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.fhir.mapper.AuditEventMapper;
import com.g4.msmdpclinique.fhir.search.DateRangeFilter;
import com.g4.msmdpclinique.service.AuditEventSearchService;
import com.g4.msmdpclinique.web.dto.fhir.FhirBundle;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.ForwardedHeaderUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Forensic AuditEvent search endpoint (S3 M4 query). */
@RestController
public class AuditEventReadController {

    private final AuditEventSearchService searchService;
    private final AuditEventMapper auditEventMapper;

    public AuditEventReadController(AuditEventSearchService searchService, AuditEventMapper auditEventMapper) {
        this.searchService = searchService;
        this.auditEventMapper = auditEventMapper;
    }

    @GetMapping("/fhir/v1/mdp/AuditEvent")
    public FhirBundle search(
            @RequestParam(value = "agent", required = false) String agent,
            @RequestParam(value = "date", required = false) List<String> date,
            @RequestParam(value = "_count", required = false) Integer count,
            @RequestParam(value = "_page", required = false) Integer page,
            HttpServletRequest request) {
        requireAgentAndWindow(agent, date);
        AuditEventSearchService.Page result = searchService.search(agent, date, count, page);
        var events = result.items().stream()
                .map(auditEventMapper::toFhir)
                .toList();

        List<FhirBundle.Link> links = null;
        if (result.hasNext()) {
            UriComponentsBuilder nextUri = publicUri(request)
                    .queryParam("_count", result.count())
                    .queryParam("_page", result.page() + 1);
            if (agent != null && !agent.isBlank()) {
                nextUri.queryParam("agent", encode(agent.trim()));
            }
            if (date != null) {
                for (String d : date) {
                    if (d != null && !d.isBlank()) {
                        nextUri.queryParam("date", encode(d));
                    }
                }
            }
            links = List.of(new FhirBundle.Link("next", nextUri.build().toUriString()));
        }

        return FhirBundle.searchset(events, result.total(), links);
    }

    /**
     * The absolute URL of this search as the caller addressed it, without its query: S3 follows the {@code next}
     * link as given. Behind the api-gateway the public scheme, host and port are in {@code X-Forwarded-*}. They
     * are read here only, not through {@code server.forward-headers-strategy}, which would also let a caller's
     * {@code X-Forwarded-For} become the address recorded in the audit trail (conventions.md §4).
     */
    private static UriComponentsBuilder publicUri(HttpServletRequest request) {
        ServletServerHttpRequest http = new ServletServerHttpRequest(request);
        return ForwardedHeaderUtils.adaptFromForwardedHeaders(http.getURI(), http.getHeaders()).replaceQuery(null);
    }

    /**
     * Encodes a query value in full: a {@code +} left as is (a date offset) would be read back as a space. Only the
     * colon of a time is kept, which RFC 3986 allows in a query: S3 hands the link it follows to a URI template
     * that encodes every {@code %} again, so {@code %3A} reached us as {@code %253A} and the page was refused.
     */
    private static String encode(String value) {
        return UriUtils.encode(value, StandardCharsets.UTF_8).replace("%3A", ":");
    }

    /** DPI_Reference.md §4.3: the journal is read by account and time window, never in bulk. */
    private static void requireAgentAndWindow(String agent, List<String> date) {
        DateRangeFilter range = DateRangeFilter.parse(date);
        boolean from = range.fromInclusive() != null || range.fromExclusive() != null;
        boolean to = range.toInclusive() != null || range.toExclusive() != null;
        if (agent == null || agent.isBlank() || !from || !to) {
            throw new BadRequestException("Les paramètres agent et date (ge et le) sont obligatoires.");
        }
    }
}
