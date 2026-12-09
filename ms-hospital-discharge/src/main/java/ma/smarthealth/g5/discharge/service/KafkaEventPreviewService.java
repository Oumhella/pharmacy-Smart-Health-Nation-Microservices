package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.config.DischargeProperties;
import ma.smarthealth.g5.discharge.domain.DischargeInvoice;
import ma.smarthealth.g5.discharge.domain.DischargeWorkflow;
import ma.smarthealth.g5.discharge.dto.DischargeDossierUpdatedEvent;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * Prepares the provisional Kafka event payload (discharge.dossier.updated)
 * to be published by G5 once the Kafka broker and topic contract are finalized.
 */
@Service
public class KafkaEventPreviewService {

    private final DischargeProperties properties;

    public KafkaEventPreviewService(DischargeProperties properties) {
        this.properties = properties;
    }

    public DischargeDossierUpdatedEvent buildPreview(DischargeWorkflow workflow, DischargeInvoice invoice) {
        DischargeDossierUpdatedEvent.InvoicePayload invoicePayload = invoice == null
            ? new DischargeDossierUpdatedEvent.InvoicePayload(
                workflow.getInvoiceId(),
                null,
                workflow.getInvoiceStatus() == ma.smarthealth.g5.discharge.domain.InvoiceStatus.CREATED ? "GENERATED" : workflow.getInvoiceStatus().name(),
                null,
                properties.getBilling().getCurrency()
            )
            : new DischargeDossierUpdatedEvent.InvoicePayload(
                String.valueOf(invoice.getId()),
                invoice.getInvoiceNumber(),
                invoice.getStatus().name(),
                invoice.getTotalAmount(),
                invoice.getCurrency()
            );

        return new DischargeDossierUpdatedEvent(
            "evt-" + UUID.nameUUIDFromBytes(("discharge-" + workflow.getId()).getBytes()),
            properties.getKafka().getTopic(),
            properties.getKafka().getSchemaVersion(),
            Instant.now(),
            new DischargeDossierUpdatedEvent.DischargePayload(
                workflow.getId(),
                workflow.getPatientIns(),
                workflow.getEncounterId(),
                workflow.getHospitalId(),
                workflow.getStatus(),
                invoicePayload,
                workflow.getDepartureConfirmedAt()
            )
        );
    }
}
