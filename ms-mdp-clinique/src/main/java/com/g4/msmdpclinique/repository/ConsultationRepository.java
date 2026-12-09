package com.g4.msmdpclinique.repository;

import com.g4.msmdpclinique.entity.Consultation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ConsultationRepository extends MongoRepository<Consultation, String> {

    List<Consultation> findByPatientId(String patientId);

    List<Consultation> findByDoctorInpe(String inpe);

    boolean existsByPatientIdAndDoctorInpeAndStatusNot(String patientId, String inpe, String status);

    /** Whether the patient has a consultation, not in that status, that names an establishment at all. */
    boolean existsByPatientIdAndStatusNotAndOrganizationIdNotNull(String patientId, String status);

    boolean existsByPatientIdAndStatusNotAndOrganizationId(String patientId, String status, String organizationId);

    /** The consultation holding a prescription: where a Topic C dispensation is written. */
    Optional<Consultation> findFirstByPrescriptionsId(String prescriptionId);

    /** The consultation holding a dispensation of that G2 identifier: how a replayed Topic C message is spotted. */
    boolean existsByPrescriptionsDispensationsIdentifier(String identifier);

    /** The consultations holding an attached file: how a storage key is traced to its patient. */
    List<Consultation> findByAttachedDocumentsStorageKey(String storageKey);
}
