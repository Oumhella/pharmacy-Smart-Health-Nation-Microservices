package ma.healthnation.pharmacy.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import ma.healthnation.pharmacy.config.PharmacyIntegrationSettings;
import ma.healthnation.pharmacy.dto.ShortageAlertCandidate;
import ma.healthnation.pharmacy.service.SanitarySurveillanceService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.validation.annotation.Validated;

/** Authenticated server-to-server feed; these are reviewed candidates, not citizen-published alerts. */
@Validated
@RestController
@RequestMapping("/api/v1/sentinel/pharmacy-integration")
public class CitizenShortageAlertFeedController {
    private final SanitarySurveillanceService surveillance;
    private final PharmacyIntegrationSettings settings;

    public CitizenShortageAlertFeedController(SanitarySurveillanceService surveillance,
                                              PharmacyIntegrationSettings settings) {
        this.surveillance = surveillance;
        this.settings = settings;
    }

    @GetMapping("/shortage-alert-candidates")
    public List<ShortageAlertCandidate> list(
            @RequestHeader(name = "Authorization", required = false) String authorization,
            @RequestParam(name = "region_code", required = false) @Size(max = 64) String regionCode,
            @RequestParam(required = false) @Min(1) @Max(100) Integer limit) {
        authenticate(authorization);
        return surveillance.citizenShortageCandidates(regionCode, limit);
    }

    private void authenticate(String authorization) {
        String expected = settings.apiTokenOrEmpty();
        if (expected.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Pharmacy integration endpoint is not configured.");
        }
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bearer integration token required.");
        }
        String presented = authorization.substring("Bearer ".length());
        if (presented.isBlank() || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid integration token.");
        }
    }
}
