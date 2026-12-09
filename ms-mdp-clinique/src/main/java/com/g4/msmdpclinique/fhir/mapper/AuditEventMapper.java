package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.web.dto.fhir.FhirAuditEvent;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class AuditEventMapper {

    public FhirAuditEvent toFhir(AuditEvent event) {
        AuditEvent.Agent agent = event.agent();
        FhirAuditEvent.Agent fhirAgent = agent == null ? null : new FhirAuditEvent.Agent(
                agent.role() == null ? null : List.of(FhirTypes.CodeableConcept.ofCode(agent.role())),
                agent.identity() == null ? null : new FhirAuditEvent.Who(new FhirAuditEvent.Identifier(agent.identity())),
                Boolean.TRUE,
                agent.network() == null ? null : new FhirAuditEvent.Network(agent.network()));

        AuditEvent.EntityRef entity = event.entity();
        FhirAuditEvent.Entity fhirEntity = null;
        if (entity != null) {
            List<FhirAuditEvent.Detail> details = new ArrayList<>();
            if (entity.patientId() != null) {
                details.add(new FhirAuditEvent.Detail("patient_id", entity.patientId()));
            }
            if (event.scope() != null) {
                details.add(new FhirAuditEvent.Detail("scope", event.scope()));
            }
            if (event.reason() != null) {
                details.add(new FhirAuditEvent.Detail("reason", event.reason()));
            }
            String ref = entity.patientId() != null
                    ? "Patient/" + entity.patientId()
                    : (entity.resource() != null && entity.id() != null
                            ? entity.resource() + "/" + entity.id()
                            : entity.resource());
            fhirEntity = new FhirAuditEvent.Entity(
                    ref == null ? null : FhirTypes.Reference.of(ref),
                    entity.resource() == null ? null : new FhirTypes.Coding(null, entity.resource(), null),
                    details.isEmpty() ? null : details);
        }

        return new FhirAuditEvent(
                "AuditEvent",
                event.id(),
                event.action(),
                FhirMappingSupport.formatInstant(event.recorded()),
                event.outcome(),
                fhirAgent == null ? null : List.of(fhirAgent),
                agent == null || agent.etablissement() == null ? null
                        : new FhirAuditEvent.Source(agent.etablissement()),
                fhirEntity == null ? null : List.of(fhirEntity));
    }
}
