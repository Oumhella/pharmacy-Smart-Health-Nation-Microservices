package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** FHIR R4 Bundle for searchset and collection responses. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirBundle(
        String resourceType,
        String type,
        Integer total,
        List<Link> link,
        List<Entry> entry) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Link(String relation, String url) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(Object resource) {
    }

    public static FhirBundle searchset(List<?> resources) {
        List<Entry> entries = resources.stream().map(Entry::new).toList();
        return new FhirBundle("Bundle", "searchset", entries.size(), null, entries);
    }

    public static FhirBundle searchset(List<?> resources, int total, List<Link> links) {
        List<Entry> entries = resources.stream().map(Entry::new).toList();
        return new FhirBundle("Bundle", "searchset", total, links == null || links.isEmpty() ? null : links, entries);
    }

    public static FhirBundle collection(List<?> resources) {
        List<Entry> entries = resources.stream().map(Entry::new).toList();
        return new FhirBundle("Bundle", "collection", null, null, entries);
    }
}
