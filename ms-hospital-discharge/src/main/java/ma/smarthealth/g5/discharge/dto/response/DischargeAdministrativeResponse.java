package ma.smarthealth.g5.discharge.dto.response;

import java.time.Instant;
import ma.smarthealth.g5.discharge.domain.InvoiceStatus;

/** Workflow invoice status, distinct from the invoice document status. */
public record DischargeAdministrativeResponse(Instant departureConfirmedAt, InvoiceStatus invoiceStatus, String invoiceId) {}
