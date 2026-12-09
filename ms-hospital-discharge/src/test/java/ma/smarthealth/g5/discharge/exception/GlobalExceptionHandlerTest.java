package ma.smarthealth.g5.discharge.exception;

import jakarta.validation.Valid;
import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import ma.smarthealth.g5.discharge.dto.request.CreateDischargeRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TestController()).setControllerAdvice(handler).build();

    @Test void businessExceptionsHaveExpectedStatusAndCodes() {
        assertProblem(handler.notFound(), 404, "DISCHARGE_NOT_FOUND");
        assertProblem(handler.stepNotFound(), 404, "DISCHARGE_STEP_NOT_FOUND");
        assertProblem(handler.alreadyExists(), 409, "DISCHARGE_ALREADY_EXISTS");
        assertProblem(handler.invalidTransition(), 409, "INVALID_DISCHARGE_TRANSITION");
        assertProblem(handler.validationFailed(), 422, "DISCHARGE_VALIDATION_FAILED");
        assertProblem(handler.dpiUnavailable(), 503, "DPI_SERVICE_UNAVAILABLE");
        assertThatThrownBy(() -> handler.security(new AccessDeniedException("denied"))).isInstanceOf(AccessDeniedException.class);
    }

    private static void assertProblem(org.springframework.http.ProblemDetail problem, int status, String code) {
        assertThat(problem.getStatus()).isEqualTo(status);
        assertThat(problem.getProperties()).containsEntry("code", code);
    }

    @Test void bodyValidationNeverReturnsRejectedValues() throws Exception {
        mvc.perform(post("/test").contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"" + "s".repeat(101) + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[0].field").value("encounterId"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("s".repeat(101)))));
        mvc.perform(post("/test").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test void exceptionResponsesHideInternalAndSensitiveMessages() throws Exception {
        mvc.perform(get("/test/unexpected")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret clinical SQL"))));
        mvc.perform(get("/test/transition")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_DISCHARGE_TRANSITION"));
    }

    @Test void constraintViolationsUseSafeFieldMessages() {
        var validator = jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();
        var violations = validator.validate(new CreateDischargeRequest("secret".repeat(20)));
        var response = handler.constraintValidation(new jakarta.validation.ConstraintViolationException(violations));
        assertProblem(response, 400, "VALIDATION_ERROR");
        assertThat(response.getProperties().get("errors").toString())
                .contains("encounterId", "Invalid value.").doesNotContain("secret");
    }

    @RestController static class TestController {
        @PostMapping("/test") void validate(@Valid @RequestBody CreateDischargeRequest request) {}
        @GetMapping("/test/unexpected") void fail() { throw new IllegalStateException("secret clinical SQL"); }
        @GetMapping("/test/transition") void transition() { throw new InvalidDischargeTransitionException(DischargeStatus.PREPARING, DischargeStatus.COMPLETED); }
    }
}
