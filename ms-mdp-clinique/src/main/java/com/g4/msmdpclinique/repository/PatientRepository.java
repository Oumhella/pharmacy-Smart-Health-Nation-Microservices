package com.g4.msmdpclinique.repository;

import com.g4.msmdpclinique.entity.Patient;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface PatientRepository extends MongoRepository<Patient, String> {

    Optional<Patient> findByIns(String ins);
}
