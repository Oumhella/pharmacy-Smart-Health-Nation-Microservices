package com.g4.msmdpclinique.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.Consultation.Organization;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Names and types behind {@code Organization/{id}} references, until a real registry exists. */
@Component
public class OrganizationCatalog {

    private final Map<String, Organization> byId;

    public OrganizationCatalog(ObjectMapper objectMapper) throws IOException {
        try (InputStream in = new ClassPathResource("organizations.json").getInputStream()) {
            List<Organization> organizations = objectMapper.readValue(in, new TypeReference<>() {
            });
            byId = organizations.stream().collect(Collectors.toUnmodifiableMap(Organization::id, Function.identity()));
        }
    }

    public Optional<Organization> find(String id) {
        return Optional.ofNullable(byId.get(id));
    }
}
