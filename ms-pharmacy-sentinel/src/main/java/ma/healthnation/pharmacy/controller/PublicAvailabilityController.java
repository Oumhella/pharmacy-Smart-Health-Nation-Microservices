package ma.healthnation.pharmacy.controller;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sentinel/public")
class PublicAvailabilityController {
    private final JdbcTemplate db;

    PublicAvailabilityController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping("/medications")
    List<PublicMedication> search(@RequestParam @NotBlank @Size(min = 2, max = 120) String query) {
        String term = query.strip();
        return db.query("""
            SELECT id, brand_name, international_nonproprietary_name, pharmaceutical_form, ordonnance_requise
            FROM medication_catalog
            WHERE active AND (lower(code) = lower(?) OR strpos(lower(brand_name), lower(?)) > 0
                OR strpos(lower(international_nonproprietary_name), lower(?)) > 0)
            ORDER BY brand_name, system, code LIMIT 50
            """, (row, index) -> new PublicMedication(row.getObject("id", UUID.class), row.getString("brand_name"),
                row.getString("international_nonproprietary_name"), row.getString("pharmaceutical_form"),
                row.getBoolean("ordonnance_requise")), term, term, term);
    }

    @GetMapping("/availability")
    List<AvailableOffice> availability(@RequestParam("medication_id") UUID medicationId,
                                       @RequestParam("province_code") @NotBlank @Size(max = 32) String provinceCode) {
        return db.query("""
            SELECT o.code, o.name, o.address, o.province_code, o.latitude, o.longitude, i.updated_at
            FROM pharmacy_inventory i
            JOIN pharmacy_office o ON o.code = i.pharmacy_code
            JOIN medication_catalog m ON m.id = i.medication_id
            WHERE i.medication_id = ? AND o.province_code = ? AND i.quantity > 0 AND o.active AND m.active
            ORDER BY o.name, o.code
            """, (row, index) -> new AvailableOffice(row.getString("code"), row.getString("name"),
                row.getString("address"), row.getString("province_code"), row.getBigDecimal("latitude"),
                row.getBigDecimal("longitude"), row.getObject("updated_at", OffsetDateTime.class)),
            medicationId, provinceCode.strip());
    }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record PublicMedication(UUID medicationId, String displayName, String activeIngredient,
                                   String form, boolean prescriptionRequired) {}

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    public record AvailableOffice(String pharmacyId, String name, String address, String provinceCode,
                                   BigDecimal latitude, BigDecimal longitude, OffsetDateTime availabilityLastUpdatedAt) {}
}
