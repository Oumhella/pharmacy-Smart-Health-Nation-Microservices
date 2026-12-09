package ma.smarthealth.g5.discharge.dto;

public record PatientSummaryDto(
    String ins,
    String nom,
    String prenom,
    String gender,
    String birthDate,
    String dataSource
) {}
