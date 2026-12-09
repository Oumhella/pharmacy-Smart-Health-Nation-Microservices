package com.g1.msidentiteins.service.compte;

import com.g1.msidentiteins.entity.AgentAgence;
import com.g1.msidentiteins.entity.MembreComiteCertification;
import com.g1.msidentiteins.entity.Medecin;
import com.g1.msidentiteins.entity.Role;
import com.g1.msidentiteins.entity.StatutAffectation;
import com.g1.msidentiteins.entity.StatutCompte;
import com.g1.msidentiteins.entity.UniteAgence;
import com.g1.msidentiteins.entity.User;
import com.g1.msidentiteins.mapper.AgentAgenceMapperImpl;
import com.g1.msidentiteins.mapper.MedecinMapperImpl;
import com.g1.msidentiteins.mapper.MembreComiteCertificationMapperImpl;
import com.g1.msidentiteins.repository.AgentAgenceRepository;
import com.g1.msidentiteins.repository.MedecinRepository;
import com.g1.msidentiteins.repository.MembreComiteCertificationRepository;
import com.g1.msidentiteins.web.dto.compte.AffectationRequest;
import com.g1.msidentiteins.web.dto.compte.AgentAgenceCreateRequest;
import com.g1.msidentiteins.web.dto.compte.AgentAgenceResponse;
import com.g1.msidentiteins.web.dto.compte.FinMandatRequest;
import com.g1.msidentiteins.web.dto.compte.MedecinCreateRequest;
import com.g1.msidentiteins.web.dto.compte.MedecinResponse;
import com.g1.msidentiteins.web.dto.compte.MembreComiteCertificationCreateRequest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RoleServicesTest {

    @Nested
    class AgentAgence_ {

        final ServiceTestSupport t = new ServiceTestSupport();
        final AgentAgenceRepository agents = mock(AgentAgenceRepository.class);
        final AgentAgenceService service = new AgentAgenceService(t.comptes, agents, new AgentAgenceMapperImpl(t.compteMapper));

        AgentAgenceCreateRequest request(String email, String matricule) {
            return new AgentAgenceCreateRequest(ServiceTestSupport.compte(email), matricule, UniteAgence.AI_GRC, null);
        }

        @Test
        void createCreatesUserWithFixedRoleThenRoleRow() {
            when(agents.save(any())).thenAnswer(i -> i.getArgument(0));

            AgentAgenceResponse response = service.create(request("  Agent.One@Example.MA ", "MAT-1"));

            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(t.users).save(saved.capture());
            User user = saved.getValue();
            assertThat(user.getRoles()).containsExactly(Role.AGENT_AGENCE);
            assertThat(user.getEmail()).isEqualTo("agent.one@example.ma");
            assertThat(user.getPasswordHash()).isNull();                       // CIN + OTP login, no password
            assertThat(user.getCin()).isEqualTo(ServiceTestSupport.cinFor("agent.one@example.ma"));
            assertThat(user.getStatutCompte()).isEqualTo(StatutCompte.ACTIF);
            assertThat(user.getCreatedBy()).isEqualTo("system");

            assertThat(response.compte().roles()).containsExactly(Role.AGENT_AGENCE);
            assertThat(response.matriculeAgence()).isEqualTo("MAT-1");
            assertThat(response.statutAffectation()).isEqualTo(StatutAffectation.ACTIVE);   // default
        }

        @Test
        void duplicateEmailIsRejectedBeforeAnythingIsSaved() {
            when(t.users.existsByEmailIgnoreCase("taken@example.ma")).thenReturn(true);

            ServiceTestSupport.assertApiError(() -> service.create(request("Taken@example.ma", "MAT-2")),
                    HttpStatus.CONFLICT, "EMAIL_DEJA_UTILISE");
            verify(t.users, never()).save(any());
            verify(agents, never()).save(any());
        }

        @Test
        void duplicateMatriculeIsRejectedBeforeAnythingIsSaved() {
            when(agents.existsByMatriculeAgence("MAT-3")).thenReturn(true);

            ServiceTestSupport.assertApiError(() -> service.create(request("new@example.ma", " MAT-3 ")),
                    HttpStatus.CONFLICT, "IDENTIFIANT_DEJA_UTILISE");
            verify(t.users, never()).save(any());
        }

        @Test
        void getByIdOfAnotherRoleIsNotFound() {
            when(t.users.findById(7L)).thenReturn(Optional.of(ServiceTestSupport.user(7, Role.MEDECIN)));

            ServiceTestSupport.assertApiError(() -> service.getById(7L), HttpStatus.NOT_FOUND, "COMPTE_INTROUVABLE");
        }

        @Test
        void unknownIdIsNotFound() {
            when(t.users.findById(8L)).thenReturn(Optional.empty());

            ServiceTestSupport.assertApiError(() -> service.getById(8L), HttpStatus.NOT_FOUND, "COMPTE_INTROUVABLE");
        }

        @Test
        void deleteIsSoft() {
            User user = ServiceTestSupport.user(9, Role.AGENT_AGENCE);
            when(t.users.findById(9L)).thenReturn(Optional.of(user));

            service.delete(9L);

            assertThat(user.getStatutCompte()).isEqualTo(StatutCompte.INACTIF);
            verify(t.users, never()).delete(any());
            verify(agents, never()).delete(any());
        }
    }

    @Nested
    class MembreComiteCertification_ {

        final ServiceTestSupport t = new ServiceTestSupport();
        final MembreComiteCertificationRepository membres = mock(MembreComiteCertificationRepository.class);
        final MembreComiteCertificationService service = new MembreComiteCertificationService(
                t.comptes, membres, new MembreComiteCertificationMapperImpl(t.compteMapper));

        @Test
        void mandateEndBeforeStartIsRejected() {
            var request = new MembreComiteCertificationCreateRequest(ServiceTestSupport.compte("m@example.ma"), "MAT-9",
                    "Présidente", LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 31), null);

            ServiceTestSupport.assertApiError(() -> service.create(request), HttpStatus.BAD_REQUEST, "DATES_MANDAT_INVALIDES");
            verify(t.users, never()).save(any());
        }

        @Test
        void endingAMandateChecksTheDateAndDeactivatesTheNomination() {
            User user = ServiceTestSupport.user(20, Role.MEMBRE_COMITE_CERT);
            MembreComiteCertification membre = new MembreComiteCertification();
            membre.setUser(user);
            membre.setUserId(20L);
            membre.setDateDebutMandat(LocalDate.of(2026, 1, 1));
            membre.setStatutNomination(StatutAffectation.ACTIVE);
            when(t.users.findById(20L)).thenReturn(Optional.of(user));
            when(membres.findWithUserByUserId(20L)).thenReturn(Optional.of(membre));

            ServiceTestSupport.assertApiError(() -> service.terminerMandat(20L, new FinMandatRequest(LocalDate.of(2025, 12, 31))),
                    HttpStatus.BAD_REQUEST, "DATES_MANDAT_INVALIDES");

            var response = service.terminerMandat(20L, new FinMandatRequest(LocalDate.of(2026, 12, 31)));
            assertThat(response.dateFinMandat()).isEqualTo(LocalDate.of(2026, 12, 31));
            assertThat(response.statutNomination()).isEqualTo(StatutAffectation.INACTIVE);
        }
    }

    @Nested
    class Medecin_ {

        final ServiceTestSupport t = new ServiceTestSupport();
        final MedecinRepository medecins = mock(MedecinRepository.class);
        final MedecinService service = new MedecinService(t.comptes, medecins,
                new MedecinMapperImpl(t.compteMapper, t.affectationMapper), t.affectations);

        @Test
        void createSavesAccountRoleRowAndAffectations() {
            when(medecins.save(any())).thenAnswer(i -> i.getArgument(0));

            MedecinResponse response = service.create(new MedecinCreateRequest(ServiceTestSupport.compte("dr@example.ma"),
                    "ORD-1", "Cardiologie", List.of(
                    new AffectationRequest("CHU-RAB-01", "Cardiologie", null),
                    new AffectationRequest("HOP-RAB-02", "Urgences", StatutAffectation.INACTIVE))));

            assertThat(response.compte().roles()).containsExactly(Role.MEDECIN);
            assertThat(response.affectations()).hasSize(2);
            assertThat(response.affectations().get(0).statut()).isEqualTo(StatutAffectation.ACTIVE);  // default
            ArgumentCaptor<Medecin> medecin = ArgumentCaptor.forClass(Medecin.class);
            verify(medecins).save(medecin.capture());
            assertThat(medecin.getValue().getUser().getId()).isEqualTo(response.compte().id());
        }

        @Test
        void duplicateNumeroOrdreIsRejected() {
            when(medecins.existsByNumeroOrdre("ORD-2")).thenReturn(true);

            ServiceTestSupport.assertApiError(() -> service.create(new MedecinCreateRequest(
                            ServiceTestSupport.compte("dr2@example.ma"), "ORD-2", "Pédiatrie", null)),
                    HttpStatus.CONFLICT, "IDENTIFIANT_DEJA_UTILISE");
        }

        @Test
        void blankNumeroOrdreIsStoredAsNullAndNotCheckedForUniqueness() {
            when(medecins.save(any())).thenAnswer(i -> i.getArgument(0));

            MedecinResponse response = service.create(new MedecinCreateRequest(
                    ServiceTestSupport.compte("dr3@example.ma"), "  ", "Pédiatrie", null));

            assertThat(response.numeroOrdre()).isNull();
            verify(medecins, never()).existsByNumeroOrdre(any());
        }
    }

    @Test
    void getAgentOfWrongRoleNeverReachesRoleTable() {
        ServiceTestSupport t = new ServiceTestSupport();
        AgentAgenceRepository agents = mock(AgentAgenceRepository.class);
        AgentAgenceService service = new AgentAgenceService(t.comptes, agents, new AgentAgenceMapperImpl(t.compteMapper));
        when(t.users.findById(1L)).thenReturn(Optional.of(ServiceTestSupport.user(1, Role.CHERCHEUR)));

        ServiceTestSupport.assertApiError(() -> service.getById(1L), HttpStatus.NOT_FOUND, "COMPTE_INTROUVABLE");
        verify(agents, never()).findWithUserByUserId(any());
        assertThat(new AgentAgence().getUserId()).isNull();
    }
}
