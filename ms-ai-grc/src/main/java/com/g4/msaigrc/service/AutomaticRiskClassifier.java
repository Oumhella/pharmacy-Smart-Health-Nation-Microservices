package com.g4.msaigrc.service;

import com.g4.msaigrc.domain.PatientImpact;
import com.g4.msaigrc.domain.RiskClass;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Predicate;

/** Ordered rule table for the questionnaire-based pre-classification proposal. */
@Component
public class AutomaticRiskClassifier {
    private record Rule(Predicate<Answers> matches, RiskClass riskClass) { }
    public record Answers(boolean influencesClinicalDecision, boolean humanOversight, PatientImpact patientImpact) { }

    private final List<Rule> rules = List.of(
            new Rule(a -> a.influencesClinicalDecision() && !a.humanOversight(), RiskClass.HIGH),
            new Rule(a -> a.influencesClinicalDecision() && a.humanOversight() && a.patientImpact() == PatientImpact.SERIOUS, RiskClass.HIGH),
            new Rule(a -> a.influencesClinicalDecision() && a.humanOversight(), RiskClass.MEDIUM),
            new Rule(a -> !a.influencesClinicalDecision() && a.patientImpact() == PatientImpact.SERIOUS, RiskClass.MEDIUM),
            new Rule(a -> !a.influencesClinicalDecision(), RiskClass.LOW));

    public RiskClass classify(Answers answers) {
        return rules.stream().filter(rule -> rule.matches().test(answers)).map(Rule::riskClass)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Questionnaire answers are incomplete."));
    }
}
