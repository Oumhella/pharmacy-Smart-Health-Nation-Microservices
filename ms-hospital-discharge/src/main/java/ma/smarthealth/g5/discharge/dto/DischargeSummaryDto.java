package ma.smarthealth.g5.discharge.dto;

import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import ma.smarthealth.g5.discharge.domain.InvoiceStatus;

import java.time.Instant;

public record DischargeSummaryDto(
    Long id,
    String patientIns,
    String encounterId,
    String doctorInpe,
    String hospitalId,
    DischargeStatus status,
    Instant medicalValidatedAt,
    String invoiceId,
    String invoiceStatus,
    Instant departureConfirmedAt,
    String confirmedBy,
    Instant updatedAt,
    InvoiceStatus workflowInvoiceStatus
) {
    public DischargeSummaryDto(Long id, String patientIns, String encounterId, String doctorInpe, String hospitalId,
            DischargeStatus status, Instant medicalValidatedAt, String invoiceId, String invoiceStatus,
            Instant departureConfirmedAt, String confirmedBy, Instant updatedAt) {
        this(id, patientIns, encounterId, doctorInpe, hospitalId, status, medicalValidatedAt, invoiceId, invoiceStatus,
                departureConfirmedAt, confirmedBy, updatedAt,
                "GENERATED".equals(invoiceStatus) ? InvoiceStatus.CREATED : InvoiceStatus.valueOf(invoiceStatus));
    }
}
