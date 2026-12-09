package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.repository.PatientRepository;
import com.g4.msmdpclinique.web.NotFoundException;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** Resolves patients by internal S4 id or by INS. */
@Service
public class PatientReadService {

    private final PatientRepository patients;

    public PatientReadService(PatientRepository patients) {
        this.patients = patients;
    }

    public Patient getByIdOrIns(String idOrIns) {
        return findByIdOrIns(idOrIns)
                .orElseThrow(() -> new NotFoundException("Patient introuvable : " + idOrIns));
    }

    public Optional<Patient> findByIdOrIns(String idOrIns) {
        return patients.findById(idOrIns).or(() -> patients.findByIns(idOrIns));
    }

    public Optional<Patient> findByIns(String ins) {
        return patients.findByIns(ins);
    }
}
