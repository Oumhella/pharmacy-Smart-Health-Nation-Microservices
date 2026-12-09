package com.g3.msrecherche.dto.comite;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g3.msrecherche.entity.TypeDecision;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DecisionRequestTest {

    private static jakarta.validation.ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void acceptationSansCommentaireEstValide() {
        assertThat(validator.validate(new DecisionRequest(TypeDecision.ACCEPTE, null))).isEmpty();
    }

    @Test
    void refusAvecCommentaireEstValide() {
        assertThat(validator.validate(new DecisionRequest(TypeDecision.REFUSE, "Périmètre trop large"))).isEmpty();
    }

    @Test
    void refusSansCommentaireEstRejete() {
        Set<ConstraintViolation<DecisionRequest>> violations =
                validator.validate(new DecisionRequest(TypeDecision.REFUSE, "   "));

        assertThat(violations).extracting(ConstraintViolation::getMessage)
                .containsExactly("le commentaire est obligatoire en cas de refus");
    }

    @Test
    void decisionManquanteEstRejetee() {
        Set<ConstraintViolation<DecisionRequest>> violations = validator.validate(new DecisionRequest(null, null));

        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("decision");
    }

    @Test
    void commentaireTropLongEstRejete() {
        Set<ConstraintViolation<DecisionRequest>> violations =
                validator.validate(new DecisionRequest(TypeDecision.ACCEPTE, "x".repeat(2001)));

        assertThat(violations).extracting(v -> v.getPropertyPath().toString()).containsExactly("commentaire");
    }

    @Test
    void leJsonEstBienLuEtLaRegleNEstPasSerialisee() throws Exception {
        ObjectMapper json = new ObjectMapper();

        DecisionRequest lu = json.readValue("{\"decision\":\"REFUSE\",\"commentaire\":\"Motif\"}", DecisionRequest.class);

        assertThat(lu).isEqualTo(new DecisionRequest(TypeDecision.REFUSE, "Motif"));
        assertThat(json.writeValueAsString(lu)).doesNotContain("commentaireFourniSiRefus");
    }
}
