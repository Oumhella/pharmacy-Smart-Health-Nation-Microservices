package com.g4.msmdpclinique.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** DPI_Reference.md §2.1. Stored and serialized names are those of the reference. */
@Document("patients")
public record Patient(
        @Id String id,
        String ins,
        String cin,
        boolean active,
        String nom,
        String prenom,
        String gender,
        LocalDate birthDate,
        String address,
        String ville,
        @Field("phone_number") @JsonProperty("phone_number") String phoneNumber,
        String email,
        Insurance insurance,
        List<Allergy> allergies,
        List<PatientCondition> conditions,
        @Field("research_consent") @JsonProperty("research_consent") ResearchConsent researchConsent) {

    public record Insurance(
            String organisme,
            String numeroBeneficiaire,
            String statut,
            LocalDate dateDebut,
            LocalDate dateFin,
            Ald ald) {
    }

    public record Ald(boolean actif, String pathologie, LocalDate dateReconnaissance) {
    }

    public record Allergy(
            @Field("id") String id,
            String substance,
            String type,
            String criticality,
            String status,
            String manifestation,
            String severity,
            LocalDate recordedDate) {

        public Allergy withId(String newId) {
            return new Allergy(newId, substance, type, criticality, status, manifestation, severity, recordedDate);
        }
    }

    public record PatientCondition(
            @Field("id") String id,
            String code,
            String text,
            String status,
            LocalDate onsetDate) {
    }

    public record ResearchConsent(
            boolean granted,
            @Field("updated_at") @JsonProperty("updated_at") Instant updatedAt,
            @Field("updated_by") @JsonProperty("updated_by") String updatedBy) {
    }
}
