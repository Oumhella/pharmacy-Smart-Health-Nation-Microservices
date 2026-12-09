package ma.smarthealth.g5.discharge.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record BillableItemDto(
    @NotBlank @Size(max = 64) String itemCode,
    @NotBlank @Size(max = 200) String label,
    @NotBlank @Size(max = 50) String category,
    @Min(1) int quantity,
    @NotNull @DecimalMin("0.00") BigDecimal unitPrice
) {}
