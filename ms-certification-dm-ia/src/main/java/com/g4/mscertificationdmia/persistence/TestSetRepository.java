package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.TestSet;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TestSetRepository extends JpaRepository<TestSet, UUID> {

    List<TestSet> findAllByOrderByCreatedAtDesc();

    List<TestSet> findByRetiredAtIsNullOrderByCreatedAtDesc();
}
