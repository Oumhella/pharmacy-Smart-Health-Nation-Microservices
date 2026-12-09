package com.g4.msaigrc.persistence.entity;

import com.g4.msaigrc.domain.PatientImpact;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "risk_questionnaire")
public class RiskQuestionnaireEntity {
    @Id
    @Column(name = "ai_system_id")
    private UUID aiSystemId;
    @Column(name = "influences_clinical_decision")
    private Boolean influencesClinicalDecision;
    @Column(name = "human_oversight")
    private Boolean humanOversight;
    @Enumerated(EnumType.STRING)
    @Column(name = "patient_impact", length = 16)
    private PatientImpact patientImpact;

    protected RiskQuestionnaireEntity() { }

    public RiskQuestionnaireEntity(UUID aiSystemId, Boolean influencesClinicalDecision,
                                   Boolean humanOversight, PatientImpact patientImpact) {
        this.aiSystemId = aiSystemId;
        this.influencesClinicalDecision = influencesClinicalDecision;
        this.humanOversight = humanOversight;
        this.patientImpact = patientImpact;
    }

    public UUID getAiSystemId() { return aiSystemId; }
    public Boolean getInfluencesClinicalDecision() { return influencesClinicalDecision; }
    public Boolean getHumanOversight() { return humanOversight; }
    public PatientImpact getPatientImpact() { return patientImpact; }

    public void updateAnswers(Boolean influencesClinicalDecision, Boolean humanOversight, PatientImpact patientImpact) {
        this.influencesClinicalDecision = influencesClinicalDecision;
        this.humanOversight = humanOversight;
        this.patientImpact = patientImpact;
    }
}
