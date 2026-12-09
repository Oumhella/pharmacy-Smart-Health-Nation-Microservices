package ma.smarthealth.g5.portal.security;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.server.ResponseStatusException;

@Component
public class UserContextResolver {
    private final boolean oidcMode;

    public UserContextResolver(@Value("${app.auth.mode}") String authMode) {
        this.oidcMode = "oidc".equalsIgnoreCase(authMode);
    }

    public UserContext resolve(Jwt jwt, String requestedHospitalId, boolean requireActiveHospital) {
        String userId = jwt.getClaimAsString("uid");
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token uid claim is missing");
        }

        List<String> roles = readRoles(jwt);
        String role = readRole(roles);
        List<String> hospitalIds = readHospitalIds(jwt);
        String tokenHospitalId = jwt.getClaimAsString("etablissement_actif");
        if (oidcMode && hospitalIds.size() != 1 && (tokenHospitalId == null || tokenHospitalId.isBlank()) && requireActiveHospital) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Reconnectez-vous en sélectionnant un établissement actif auprès de G1");
        }
        if (tokenHospitalId != null && !tokenHospitalId.isBlank()
                && requestedHospitalId != null && !requestedHospitalId.equals(tokenHospitalId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Requested hospital does not match the active hospital in the G1 token");
        }
        String activeHospitalId = tokenHospitalId == null || tokenHospitalId.isBlank()
                ? (oidcMode && hospitalIds.size() == 1 ? hospitalIds.get(0) : requestedHospitalId)
                : tokenHospitalId;

        if (requireActiveHospital && (activeHospitalId == null || activeHospitalId.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select an authorized active hospital");
        }
        if (activeHospitalId != null && !hospitalIds.contains(activeHospitalId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Hospital is not assigned to this user");
        }

        return new UserContext(
                userId,
                oidcMode ? jwt.getClaimAsString("inpe") : firstNonBlank(jwt.getClaimAsString("inpe"), jwt.getClaimAsString("professional_id")),
                firstNonBlank(jwt.getClaimAsString("name"),
                        firstNonBlank(jwt.getClaimAsString("email"), userId)),
                role,
                roles,
                hospitalIds,
                activeHospitalId,
                jwt.getTokenValue());
    }

    private String firstNonBlank(String preferred, String alternate) {
        return preferred != null && !preferred.isBlank() ? preferred : alternate;
    }

    private List<String> readRoles(Jwt jwt) {
        java.util.ArrayList<String> roles = new java.util.ArrayList<>();
        Object roleList = jwt.getClaim("roles");
        if (roleList instanceof Collection<?> roleValues) {
            roleValues.stream().filter(String.class::isInstance).map(String.class::cast)
                    .map(this::normalizeRole).forEach(roles::add);
        }
        Object realmAccess = oidcMode ? null : jwt.getClaim("realm_access");
        if (realmAccess instanceof Map<?, ?> realm && realm.get("roles") instanceof Collection<?> realmRoles) {
            realmRoles.stream().filter(String.class::isInstance).map(String.class::cast)
                    .map(this::normalizeRole).forEach(roles::add);
        }
        String scalarRole = oidcMode ? null : jwt.getClaimAsString("role");
        if (scalarRole != null) {
            roles.add(normalizeRole(scalarRole));
        }
        return roles.stream().distinct().toList();
    }

    private String readRole(List<String> roles) {
        if (roles.contains("MEDECIN")) {
            return "MEDECIN";
        }
        if (roles.contains("RECEPTIONNISTE")) {
            return "RECEPTIONNISTE";
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token does not contain a supported G5 role");
    }

    private String normalizeRole(String role) {
        String normalized = role.toUpperCase();
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5);
        }
        return normalized;
    }

    private List<String> readHospitalIds(Jwt jwt) {
        Object hospitals = jwt.getClaim("etablissements");
        if (!oidcMode && hospitals == null) {
            hospitals = jwt.getClaim("hospital_ids");
        }
        if (!oidcMode && hospitals == null) {
            hospitals = jwt.getClaim("hospitals");
        }
        if (!(hospitals instanceof Collection<?> values)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Token does not contain assigned hospitals");
        }
        return values.stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
    }
}
