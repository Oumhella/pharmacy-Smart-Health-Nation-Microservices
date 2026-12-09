package com.g1.msidentiteins.service.compte;

import com.g1.msidentiteins.config.EtablissementProperties;
import com.g1.msidentiteins.entity.AffectationEtablissement;
import com.g1.msidentiteins.entity.Role;
import com.g1.msidentiteins.entity.ServiceHospitalier;
import com.g1.msidentiteins.entity.StatutAffectation;
import com.g1.msidentiteins.entity.StatutCompte;
import com.g1.msidentiteins.entity.User;
import com.g1.msidentiteins.mapper.AffectationMapper;
import com.g1.msidentiteins.repository.AffectationEtablissementRepository;
import com.g1.msidentiteins.repository.UserRepository;
import com.g1.msidentiteins.web.dto.compte.AffectationRequest;
import com.g1.msidentiteins.web.dto.compte.AffectationResponse;
import com.g1.msidentiteins.web.dto.compte.AffectationUpdateRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Établissement affectations of MEDECIN, DECLARANT_HOPITAL and RECEPTIONNISTE accounts, with the
 * per-role rules ({@link AccountRoles#affectationPolicy}):
 * <ul>
 *     <li>MEDECIN: any number, {@code service_affectation} required free text;</li>
 *     <li>DECLARANT_HOPITAL: any number, {@code service_affectation} one of DSI / RSSI / SOC_LOCAL;</li>
 *     <li>RECEPTIONNISTE: at most one ACTIVE affectation, {@code service_affectation} optional;</li>
 *     <li>any other role: no affectation.</li>
 * </ul>
 * An affectation belongs to one role of the account (an account may hold several roles, each
 * with its own affectations and rule). Affectations are only deactivated, except when their role is
 * taken away from the account ({@link #deleteAll}). The établissement code must be in
 * {@link EtablissementProperties} (G3's reference list by default), stored in its reference spelling.
 */
@Service
@Transactional
public class AffectationEtablissementService {

    private final AffectationEtablissementRepository affectations;
    private final UserRepository users;
    private final AffectationMapper mapper;
    private final EtablissementProperties etablissements;

    public AffectationEtablissementService(AffectationEtablissementRepository affectations, UserRepository users,
                                           AffectationMapper mapper, EtablissementProperties etablissements) {
        this.affectations = affectations;
        this.users = users;
        this.mapper = mapper;
        this.etablissements = etablissements;
    }

    // ------------------------------------------------------------------ for authentication

    /**
     * Établissements the account may work for, all roles together: its ACTIVE affectations, or none
     * if the account is inactive (one entry per établissement). Intended for authentication: putting
     * the authorised établissements in the token and validating the one selected at login.
     */
    @Transactional(readOnly = true)
    public List<AffectationResponse> listEtablissementsAutorises(Long userId) {
        User user = users.findById(userId).orElseThrow(() -> CompteErrors.compteIntrouvable(userId));
        return activeAffectations(user);
    }

    // ------------------------------------------------------------------ role-checked operations (controllers)

    @Transactional(readOnly = true)
    public List<AffectationResponse> listEtablissementsAutorises(Role expectedRole, Long userId) {
        User user = requireUser(expectedRole, userId);
        if (user.getStatutCompte() != StatutCompte.ACTIF) {
            return List.of();
        }
        return mapper.toResponses(affectations.findAllByUserIdAndRole(userId, expectedRole).stream()
                .filter(a -> a.getStatut() == StatutAffectation.ACTIVE).toList());
    }

    @Transactional(readOnly = true)
    public List<AffectationResponse> list(Role expectedRole, Long userId) {
        requireUser(expectedRole, userId);
        return mapper.toResponses(affectations.findAllByUserIdAndRole(userId, expectedRole));
    }

    public AffectationResponse add(Role expectedRole, Long userId, AffectationRequest request) {
        User user = requireUser(expectedRole, userId);
        return mapper.toResponse(addAll(user, expectedRole, List.of(request)).get(0));
    }

    public AffectationResponse update(Role expectedRole, Long userId, Long affectationId,
                                      AffectationUpdateRequest request) {
        requireUser(expectedRole, userId);
        AffectationEtablissement affectation = affectations.findByIdAndUserIdAndRole(affectationId, userId, expectedRole)
                .orElseThrow(() -> CompteErrors.affectationIntrouvable(affectationId));

        boolean wasActive = affectation.getStatut() == StatutAffectation.ACTIVE;
        mapper.update(request, affectation);
        affectation.setServiceAffectation(validatedService(expectedRole, affectation.getServiceAffectation()));
        if (!wasActive && affectation.getStatut() == StatutAffectation.ACTIVE) {
            requireNoOtherActive(expectedRole, userId);
        }
        return mapper.toResponse(affectation);
    }

    public AffectationResponse deactivate(Role expectedRole, Long userId, Long affectationId) {
        requireUser(expectedRole, userId);
        AffectationEtablissement affectation = affectations.findByIdAndUserIdAndRole(affectationId, userId, expectedRole)
                .orElseThrow(() -> CompteErrors.affectationIntrouvable(affectationId));
        affectation.setStatut(StatutAffectation.INACTIVE);
        return mapper.toResponse(affectation);
    }

    // ------------------------------------------------------------------ for the role services

    /**
     * Validates and saves new affectations of one role of an account (in the caller's transaction):
     * role allowed, known établissement, valid service, no duplicate établissement for that role (in the request or
     * already stored), and at most one ACTIVE affectation for a receptionist. Missing status = ACTIVE.
     */
    List<AffectationEtablissement> addAll(User user, Role role, List<AffectationRequest> requests) {
        if (requests == null || requests.isEmpty()) {
            return List.of();
        }
        if (AccountRoles.affectationPolicy(role) == AccountRoles.AffectationPolicy.FORBIDDEN) {
            throw CompteErrors.affectationNonAutorisee(role);
        }
        Set<String> seen = new HashSet<>();
        long active = affectations.countByUserIdAndRoleAndStatut(user.getId(), role, StatutAffectation.ACTIVE);
        List<AffectationEtablissement> created = new java.util.ArrayList<>();
        for (AffectationRequest request : requests) {
            String etablissementId = etablissements.canonical(request.etablissementId())
                    .orElseThrow(() -> CompteErrors.etablissementInconnu(request.etablissementId().trim(), etablissements.codes()));
            if (!seen.add(etablissementId)
                    || affectations.existsByUserIdAndRoleAndEtablissementId(user.getId(), role, etablissementId)) {
                throw CompteErrors.affectationEnDouble(etablissementId);
            }
            AffectationEtablissement affectation = mapper.toEntity(request);
            affectation.setUserId(user.getId());
            affectation.setRole(role);
            affectation.setEtablissementId(etablissementId);
            affectation.setServiceAffectation(validatedService(role, request.serviceAffectation()));
            if (affectation.getStatut() == null) {
                affectation.setStatut(StatutAffectation.ACTIVE);
            }
            if (affectation.getStatut() == StatutAffectation.ACTIVE && ++active > 1
                    && AccountRoles.affectationPolicy(role) == AccountRoles.AffectationPolicy.SINGLE_ACTIVE) {
                throw CompteErrors.affectationActiveExistante();
            }
            created.add(affectations.save(affectation));
        }
        return created;
    }

    /** One role's affectations of the given accounts, grouped by account (one query for a whole page). */
    @Transactional(readOnly = true)
    Map<Long, List<AffectationEtablissement>> byUser(Role role, Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return affectations.findAllByRoleAndUserIdIn(role, userIds).stream()
                .collect(Collectors.groupingBy(AffectationEtablissement::getUserId));
    }

    @Transactional(readOnly = true)
    List<AffectationEtablissement> ofUser(Role role, Long userId) {
        return affectations.findAllByUserIdAndRole(userId, role);
    }

    /** Deletes one role's affectations, once that role has been taken away from the account. */
    void deleteAll(Role role, Long userId) {
        affectations.deleteAllByUserIdAndRole(userId, role);
    }

    // ------------------------------------------------------------------ rules

    private List<AffectationResponse> activeAffectations(User user) {
        if (user.getStatutCompte() != StatutCompte.ACTIF) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        return mapper.toResponses(affectations.findAllByUserIdAndStatut(user.getId(), StatutAffectation.ACTIVE).stream()
                .filter(a -> seen.add(a.getEtablissementId()))
                .toList());
    }

    private User requireUser(Role expectedRole, Long userId) {
        return users.findById(userId)
                .filter(user -> user.hasRole(expectedRole))
                .orElseThrow(() -> CompteErrors.compteIntrouvable(userId));
    }

    private void requireNoOtherActive(Role role, Long userId) {
        if (AccountRoles.affectationPolicy(role) == AccountRoles.AffectationPolicy.SINGLE_ACTIVE
                && affectations.countByUserIdAndRoleAndStatut(userId, role, StatutAffectation.ACTIVE) > 1) {
            throw CompteErrors.affectationActiveExistante();
        }
    }

    /** The service value to store for this role, or a 400 if it breaks the role's rule. */
    static String validatedService(Role role, String service) {
        String value = service == null ? null : service.trim();
        boolean blank = value == null || value.isEmpty();
        return switch (AccountRoles.affectationPolicy(role)) {
            case MULTIPLE_FREE_SERVICE -> {
                if (blank) {
                    throw CompteErrors.serviceAffectationInvalide(
                            "« service_affectation » est obligatoire pour un médecin.");
                }
                yield value;
            }
            case MULTIPLE_HOSPITAL_SERVICE -> {
                String upper = blank ? "" : value.toUpperCase(Locale.ROOT);
                if (Arrays.stream(ServiceHospitalier.values()).noneMatch(s -> s.name().equals(upper))) {
                    throw CompteErrors.serviceAffectationInvalide(
                            "« service_affectation » doit être l'une des valeurs " + Arrays.toString(ServiceHospitalier.values())
                                    + " pour un déclarant hôpital.");
                }
                yield upper;
            }
            case SINGLE_ACTIVE -> blank ? null : value;
            case FORBIDDEN -> throw CompteErrors.affectationNonAutorisee(role);
        };
    }
}
