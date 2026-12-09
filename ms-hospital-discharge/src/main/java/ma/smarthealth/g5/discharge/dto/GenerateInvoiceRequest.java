package ma.smarthealth.g5.discharge.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record GenerateInvoiceRequest(
    List<@NotNull @Valid BillableItemDto> additionalItems
) {}
