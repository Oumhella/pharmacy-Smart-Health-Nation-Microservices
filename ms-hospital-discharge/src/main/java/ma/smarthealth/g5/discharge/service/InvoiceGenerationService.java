package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.config.DischargeProperties;
import ma.smarthealth.g5.discharge.domain.DischargeEvent;
import ma.smarthealth.g5.discharge.domain.DischargeInvoice;
import ma.smarthealth.g5.discharge.domain.DischargeInvoiceLine;
import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import ma.smarthealth.g5.discharge.domain.DischargeWorkflow;
import ma.smarthealth.g5.discharge.domain.InvoiceStatus;
import ma.smarthealth.g5.discharge.domain.InvoiceRecordStatus;
import ma.smarthealth.g5.discharge.dto.BillableItemDto;
import ma.smarthealth.g5.discharge.dto.EncounterSummaryDto;
import ma.smarthealth.g5.discharge.dto.GenerateInvoiceRequest;
import ma.smarthealth.g5.discharge.dto.InvoiceLineDto;
import ma.smarthealth.g5.discharge.dto.InvoiceResponseDto;
import ma.smarthealth.g5.discharge.dto.PatientSummaryDto;
import ma.smarthealth.g5.discharge.exception.ApiException;
import ma.smarthealth.g5.discharge.repository.DischargeEventRepository;
import ma.smarthealth.g5.discharge.repository.DischargeInvoiceRepository;
import ma.smarthealth.g5.discharge.repository.DischargeWorkflowRepository;
import ma.smarthealth.g5.discharge.security.ReceptionistContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.Optional;

@Service
public class InvoiceGenerationService {

    private final DischargeWorkflowRepository workflowRepository;
    private final DischargeInvoiceRepository invoiceRepository;
    private final DischargeEventRepository eventRepository;
    private final G4DpiClient g4DpiClient;
    private final DischargeProperties properties;

    public InvoiceGenerationService(
        DischargeWorkflowRepository workflowRepository,
        DischargeInvoiceRepository invoiceRepository,
        DischargeEventRepository eventRepository,
        G4DpiClient g4DpiClient,
        DischargeProperties properties
    ) {
        this.workflowRepository = workflowRepository;
        this.invoiceRepository = invoiceRepository;
        this.eventRepository = eventRepository;
        this.g4DpiClient = g4DpiClient;
        this.properties = properties;
    }

    @Transactional
    public InvoiceResponseDto generateOrGetInvoice(
        Long dischargeId,
        GenerateInvoiceRequest request,
        ReceptionistContext ctx
    ) {
        DischargeWorkflow workflow = workflowRepository.findLockedById(dischargeId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DISCHARGE_NOT_FOUND", "Dossier de sortie introuvable."));
        if (!ctx.canAccessHospital(workflow.getHospitalId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "HOSPITAL_FORBIDDEN", "Accès interdit pour cet établissement.");
        }

        // Idempotency: return existing active invoice instead of creating a duplicate
        Optional<DischargeInvoice> existing = invoiceRepository.findByDischargeId(dischargeId);
        if (existing.isPresent()) {
            return toDto(existing.get());
        }

        if (workflow.getStatus() == DischargeStatus.PREPARING
            || workflow.getStatus() == DischargeStatus.WAITING_MEDICAL_VALIDATION
            || workflow.getStatus() == DischargeStatus.CANCELLED) {
            throw new ApiException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "WORKFLOW_NOT_READY_FOR_BILLING",
                "La sortie doit être médicalement validée (WAITING_DEPARTURE) avant de générer la facture."
            );
        }
        if (workflow.getMedicalValidatedAt() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MEDICAL_VALIDATION_MISSING", "La validation médicale est requise avant la facturation.");
        }

        Optional<EncounterSummaryDto> encounterOpt = g4DpiClient.findEncounterById(workflow.getEncounterId());

        DischargeInvoice invoice = new DischargeInvoice();
        invoice.setDischargeId(workflow.getId());
        invoice.setPatientIns(workflow.getPatientIns());
        invoice.setEncounterId(workflow.getEncounterId());
        invoice.setHospitalId(workflow.getHospitalId());
        invoice.setCurrency(properties.getBilling().getCurrency());
        invoice.setIssuedBy(ctx.uid());
        invoice.setStatus(InvoiceRecordStatus.GENERATED);
        invoice.setInvoiceNumber(buildInvoiceNumber(workflow.getId()));

        addBaseLines(invoice, encounterOpt.orElse(null));
        if (request != null && request.additionalItems() != null) {
            for (BillableItemDto item : request.additionalItems()) {
                addLine(invoice, item.itemCode(), item.label(), item.category(), item.quantity(), item.unitPrice());
            }
        }

        BigDecimal totalAmount = invoice.getLines().stream()
            .map(DischargeInvoiceLine::getLineTotal)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
        if (totalAmount.precision() > 12) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVOICE_AMOUNT_INVALID", "Montant de facture trop élevé.");
        }

        invoice.setTotalAmount(totalAmount);

        DischargeInvoice saved = invoiceRepository.save(invoice);

        workflow.setInvoiceId(saved.getInvoiceNumber());
        workflow.setInvoiceStatus(InvoiceStatus.CREATED);
        workflowRepository.save(workflow);

        DischargeEvent event = new DischargeEvent();
        event.setDischarge(workflow);
        event.setEventType("INVOICE_GENERATED");
        event.setActorId(ctx.uid());
        event.setDetails("Facture " + saved.getInvoiceNumber() + " générée (" + saved.getTotalAmount() + " " + saved.getCurrency() + ")");
        eventRepository.save(event);

        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public InvoiceResponseDto getInvoiceByDischargeId(Long dischargeId, ReceptionistContext ctx) {
        loadAuthorizedWorkflow(dischargeId, ctx);
        DischargeInvoice invoice = invoiceRepository.findByDischargeId(dischargeId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Aucune facture générée pour ce dossier."));
        return toDto(invoice);
    }

    @Transactional(readOnly = true)
    public List<InvoiceResponseDto> listInvoices(ReceptionistContext ctx) {
        return invoiceRepository.findByHospitalIdOrderByIssuedAtDesc(ctx.activeHospitalId()).stream()
            .map(this::toDto)
            .toList();
    }

    @Transactional(readOnly = true)
    public InvoiceResponseDto getInvoiceById(Long invoiceId, ReceptionistContext ctx) {
        DischargeInvoice invoice = invoiceRepository.findById(invoiceId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND", "Facture introuvable."));
        if (!ctx.canAccessHospital(invoice.getHospitalId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "HOSPITAL_FORBIDDEN", "Accès interdit à cette facture.");
        }
        return toDto(invoice);
    }

    private DischargeWorkflow loadAuthorizedWorkflow(Long dischargeId, ReceptionistContext ctx) {
        DischargeWorkflow workflow = workflowRepository.findById(dischargeId)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DISCHARGE_NOT_FOUND", "Dossier de sortie introuvable."));
        if (!ctx.canAccessHospital(workflow.getHospitalId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "HOSPITAL_FORBIDDEN", "Accès interdit pour cet établissement.");
        }
        return workflow;
    }

    private void addBaseLines(DischargeInvoice invoice, EncounterSummaryDto encounter) {
        DischargeProperties.BillingProperties billing = properties.getBilling();
        if (encounter == null || "IMP".equalsIgnoreCase(encounter.encounterClass())) {
            int days = 1;
            if (encounter != null && encounter.startDate() != null) {
                Instant end = encounter.endDate() != null ? encounter.endDate() : Instant.now();
                days = (int) Math.max(1, Duration.between(encounter.startDate(), end).toDays());
            }
            addLine(invoice, "SEJ-HOSP-01", "Forfait journalier d'hospitalisation (tarif démo configurable)", "SEJOUR", days, billing.getDefaultHospitalDayRate());
        } else {
            addLine(invoice, "CONS-AMB-01", "Consultation médicale (tarif démo configurable)", "CONSULTATION", 1, billing.getDefaultConsultationRate());
        }

        if (encounter != null && encounter.procedureLabels() != null) {
            int idx = 1;
            for (String label : encounter.procedureLabels()) {
                addLine(invoice, "ACTE-" + String.format("%02d", idx++), label, "ACTE_MEDICAL", 1, billing.getDefaultProcedureRate());
            }
        }
    }

    private void addLine(
        DischargeInvoice invoice,
        String code,
        String label,
        String category,
        int quantity,
        BigDecimal unitPrice
    ) {
        BigDecimal normalizedUnit = unitPrice.setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = normalizedUnit.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.HALF_UP);
        if (normalizedUnit.signum() < 0 || normalizedUnit.precision() > 12 || lineTotal.precision() > 12) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVOICE_AMOUNT_INVALID", "Montant de facture invalide.");
        }

        DischargeInvoiceLine line = new DischargeInvoiceLine();
        line.setItemCode(code);
        line.setLabel(label);
        line.setCategory(category);
        line.setQuantity(quantity);
        line.setUnitPrice(normalizedUnit);
        line.setLineTotal(lineTotal);
        invoice.addLine(line);
    }

    private String buildInvoiceNumber(Long dischargeId) {
        return "FAC-" + Year.now().getValue() + "-" + String.format("%05d", dischargeId);
    }

    public InvoiceResponseDto toDto(DischargeInvoice invoice) {
        List<InvoiceLineDto> lineDtos = invoice.getLines().stream()
            .map(l -> new InvoiceLineDto(l.getItemCode(), l.getLabel(), l.getCategory(), l.getQuantity(), l.getUnitPrice(), l.getLineTotal()))
            .toList();
        return new InvoiceResponseDto(
            invoice.getId(),
            invoice.getInvoiceNumber(),
            invoice.getDischargeId(),
            invoice.getPatientIns(),
            invoice.getEncounterId(),
            invoice.getHospitalId(),
            invoice.getCurrency(),
            invoice.getTotalAmount(),
            invoice.getStatus(),
            invoice.getIssuedAt(),
            invoice.getIssuedBy(),
            lineDtos
        );
    }
}
