package com.g4.msaigrc.persistence.repository;

import com.g4.msaigrc.persistence.entity.RiskQuestionnaireEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RiskQuestionnaireRepository extends JpaRepository<RiskQuestionnaireEntity, UUID> { }
