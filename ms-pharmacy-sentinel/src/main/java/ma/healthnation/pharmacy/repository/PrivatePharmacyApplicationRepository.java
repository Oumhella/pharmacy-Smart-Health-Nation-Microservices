package ma.healthnation.pharmacy.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PrivatePharmacyApplicationRepository {
    private static final String RETURNING_APPLICATION = """
            id, external_request_id, form_payload::text AS form_payload, status, submitted_at,
            reviewed_by_uid, reviewed_at, review_note, created_pharmacy_code
            """;

    private final JdbcTemplate jdbc;

    public PrivatePharmacyApplicationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Application(UUID id, String externalRequestId, String formPayload,
                              String status, OffsetDateTime submittedAt, String reviewedByUid,
                              OffsetDateTime reviewedAt, String reviewNote, String createdPharmacyCode) {
    }

    public record Summary(UUID requestId, String externalRequestId, String status,
                          OffsetDateTime submittedAt, String pharmacyName, String regionCode,
                          String provinceCode, String communeCode, String applicantName,
                          String applicantEmail, String responsiblePharmacistName) {}

    public Optional<Application> insertIfAbsent(UUID id, String externalRequestId, String payloadJson) {
        return jdbc.query("""
                INSERT INTO private_pharmacy_application
                    (id, external_request_id, form_payload, status)
                VALUES (?, ?, ?::jsonb, 'RECEIVED')
                ON CONFLICT (external_request_id) DO NOTHING
                RETURNING
                """ + RETURNING_APPLICATION,
                new DataClassRowMapper<>(Application.class), id, externalRequestId, payloadJson)
                .stream().findFirst();
    }

    public Optional<Application> findByExternalRequestId(String externalRequestId) {
        return jdbc.query("SELECT " + RETURNING_APPLICATION + " FROM private_pharmacy_application "
                        + "WHERE external_request_id = ?",
                new DataClassRowMapper<>(Application.class), externalRequestId).stream().findFirst();
    }

    public Optional<Application> findById(UUID id) {
        return jdbc.query("SELECT " + RETURNING_APPLICATION + " FROM private_pharmacy_application WHERE id = ?",
                new DataClassRowMapper<>(Application.class), id).stream().findFirst();
    }

    public Optional<Application> lockById(UUID id) {
        return jdbc.query("SELECT " + RETURNING_APPLICATION
                        + " FROM private_pharmacy_application WHERE id = ? FOR UPDATE",
                new DataClassRowMapper<>(Application.class), id).stream().findFirst();
    }

    public List<Summary> list(String status, int limit, long offset) {
        return jdbc.query("""
                SELECT id AS request_id, external_request_id, status, submitted_at,
                       form_payload #>> '{pharmacy,name}' AS pharmacy_name,
                       form_payload #>> '{pharmacy,regionCode}' AS region_code,
                       form_payload #>> '{pharmacy,provinceCode}' AS province_code,
                       form_payload #>> '{pharmacy,communeCode}' AS commune_code,
                       concat_ws(' ', form_payload #>> '{applicant,prenom}',
                                      form_payload #>> '{applicant,nom}') AS applicant_name,
                       form_payload #>> '{applicant,email}' AS applicant_email,
                       concat_ws(' ', form_payload #>> '{responsiblePharmacist,prenom}',
                                      form_payload #>> '{responsiblePharmacist,nom}') AS responsible_pharmacist_name
                FROM private_pharmacy_application
                WHERE (CAST(? AS varchar) IS NULL OR status = ?)
                ORDER BY submitted_at DESC, id DESC
                LIMIT ? OFFSET ?
                """, new DataClassRowMapper<>(Summary.class), status, status, limit, offset);
    }

    public long count(String status) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM private_pharmacy_application
                WHERE (CAST(? AS varchar) IS NULL OR status = ?)
                """, Long.class, status, status);
    }

    public boolean moveToReview(UUID id) {
        return jdbc.update("""
                UPDATE private_pharmacy_application
                SET status = 'UNDER_REVIEW'
                WHERE id = ? AND status = 'RECEIVED'
                """, id) == 1;
    }

    public boolean finishReview(UUID id, String status, String reviewerUid,
                                String note, String pharmacyCode) {
        return jdbc.update("""
                UPDATE private_pharmacy_application
                SET status = ?, reviewed_by_uid = ?, reviewed_at = CURRENT_TIMESTAMP,
                    review_note = ?, created_pharmacy_code = ?
                WHERE id = ? AND status = 'UNDER_REVIEW'
                """, status, reviewerUid, note, pharmacyCode, id) == 1;
    }
}
