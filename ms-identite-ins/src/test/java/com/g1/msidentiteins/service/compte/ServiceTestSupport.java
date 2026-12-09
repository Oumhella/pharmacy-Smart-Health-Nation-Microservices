package com.g1.msidentiteins.service.compte;

import com.g1.msidentiteins.config.EtablissementProperties;
import com.g1.msidentiteins.entity.Role;
import com.g1.msidentiteins.entity.StatutCompte;
import com.g1.msidentiteins.entity.User;
import com.g1.msidentiteins.mapper.AffectationMapperImpl;
import com.g1.msidentiteins.mapper.CompteMapperImpl;
import com.g1.msidentiteins.repository.AffectationEtablissementRepository;
import com.g1.msidentiteins.repository.UserRepository;
import com.g1.msidentiteins.web.ApiException;
import com.g1.msidentiteins.web.dto.compte.CompteCreateRequest;
import org.assertj.core.api.ThrowableAssert;
import org.springframework.http.HttpStatus;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Real mappers and real CompteSupport around mocked repositories, so the
 * service rules are tested without a database. {@code users.save} assigns ids like IDENTITY would.
 */
class ServiceTestSupport {

    /** G3's reference list, as in application.yml. */
    static final EtablissementProperties G3_ETABLISSEMENTS = new EtablissementProperties(java.util.List.of(
            "CHU-FES-01", "HOP-FES-02", "HOP-FES-03", "CHU-RAB-01", "HOP-RAB-02", "HOP-RAB-03",
            "HOP-TNG-01", "HOP-TNG-02", "HOP-TNG-03"));

    final UserRepository users = mock(UserRepository.class);
    final AffectationEtablissementRepository affectationRepository = mock(AffectationEtablissementRepository.class);
    final CompteMapperImpl compteMapper = new CompteMapperImpl();
    final AffectationMapperImpl affectationMapper = new AffectationMapperImpl();
    final CompteSupport comptes = new CompteSupport(users, compteMapper, new CurrentActor());
    final AffectationEtablissementService affectations =
            new AffectationEtablissementService(affectationRepository, users, affectationMapper, G3_ETABLISSEMENTS);

    private final AtomicLong ids = new AtomicLong(100);

    ServiceTestSupport() {
        lenient().when(users.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            if (user.getId() == null) {
                user.setId(ids.incrementAndGet());
            }
            return user;
        });
        lenient().when(affectationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    static CompteCreateRequest compte(String email) {
        return new CompteCreateRequest("Alami", "Youssef", cinFor(email), email, "+212600000000");
    }

    /** A valid CIN derived from the e-mail (stable, distinct per e-mail in practice). */
    static String cinFor(String email) {
        return "AB" + (100000 + Math.floorMod(email.trim().toLowerCase().hashCode(), 900000));
    }

    static User user(long id, Role role) {
        User user = new User();
        user.setId(id);
        user.setNom("Nom");
        user.setPrenom("Prenom");
        user.setEmail("user" + id + "@example.ma");
        user.setPasswordHash("{bcrypt}x");
        user.addRole(role);
        user.setStatutCompte(StatutCompte.ACTIF);
        return user;
    }

    static void assertApiError(ThrowableAssert.ThrowingCallable call, HttpStatus status, String code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    org.assertj.core.api.Assertions.assertThat(ex.getStatus()).isEqualTo(status);
                    org.assertj.core.api.Assertions.assertThat(ex.getCode()).isEqualTo(code);
                });
    }
}
