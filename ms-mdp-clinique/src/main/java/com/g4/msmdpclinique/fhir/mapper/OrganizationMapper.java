package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.dto.fhir.FhirOrganization;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrganizationMapper {

    public FhirOrganization toFhir(Consultation.Organization org) {
        return new FhirOrganization(
                "Organization",
                org.id(),
                org.id() == null ? null : List.of(new FhirOrganization.Identifier("urn:ma:etablissement", org.id())),
                org.nom(),
                org.type() == null ? null : List.of(FhirTypes.CodeableConcept.of(null, null, org.type())));
    }

    public FhirOrganization toFhir(Consultation.Pharmacie pharmacie) {
        return new FhirOrganization(
                "Organization",
                pharmacie.id(),
                pharmacie.id() == null ? null : List.of(new FhirOrganization.Identifier("urn:ma:etablissement", pharmacie.id())),
                pharmacie.nom(),
                List.of(FhirTypes.CodeableConcept.of(null, null, "pharmacy")));
    }
}
