package ma.smarthealth.g5.discharge.dto;

import java.math.BigDecimal;

public record InvoiceLineDto(
    String itemCode,
    String label,
    String category,
    int quantity,
    BigDecimal unitPrice,
    BigDecimal lineTotal
) {}
