package ma.healthnation.pharmacy.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Contract sent server-to-server by the Citizen Layer for private pharmacy onboarding. */
public record PharmacyIntegrationRequest(
        @NotNull UUID externalRequestId,
        @NotBlank @Pattern(regexp = "fr|ar|darija|zgh") String formLanguage,
        @NotNull @Valid Applicant applicant,
        @NotNull @Valid Pharmacy pharmacy,
        @NotNull @Valid ResponsiblePharmacist responsiblePharmacist,
        @NotNull @Size(max = 5) List<@Valid Document> documents,
        @NotNull @AssertTrue Boolean consent) {

    public enum ApplicantQuality {
        PHARMACIEN_RESPONSABLE,
        TITULAIRE,
        REPRESENTANT
    }

    public record Applicant(
            @NotBlank @Size(max = 100) String nom,
            @NotBlank @Size(max = 100) String prenom,
            @NotBlank @Email @Size(max = 180) String email,
            @NotBlank @Size(min = 6, max = 32) String telephone,
            @NotNull ApplicantQuality qualite) {
    }

    public record Pharmacy(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 255) String address,
            @NotBlank @Size(max = 64) String regionCode,
            @NotBlank @Size(max = 64) String provinceCode,
            @NotBlank @Size(max = 64) String communeCode,
            @Size(min = 6, max = 32) String phone,
            @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
            @Size(max = 100) String authorizationNumber) {

        @AssertTrue(message = "latitude and longitude must be provided together")
        public boolean isCoordinatesArePaired() {
            return (latitude == null) == (longitude == null);
        }
    }

    public record ResponsiblePharmacist(
            @NotBlank @Size(max = 100) String nom,
            @NotBlank @Size(max = 100) String prenom,
            @NotBlank @Size(min = 3, max = 32) String cin,
            @NotBlank @Email @Size(max = 180) String email,
            @NotBlank @Size(min = 6, max = 32) String telephone) {
    }

    public record Document(
            @NotBlank @Size(max = 180) String filename,
            @NotBlank @Size(min = 3, max = 120) String contentType,
            @Size(max = 7_000_000) String contentBase64) {
    }
}
