package com.g4.macertsoc.m2;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.incidents.ChargeurIncident;
import com.g4.macertsoc.integration.ClientCertificationS2;
import com.g4.macertsoc.integration.ClientCertificationS2.AccuseM2;
import com.g4.macertsoc.integration.ClientRegistreIaS1;
import com.g4.macertsoc.integration.ClientRegistreIaS1.InfoIaS1;
import com.g4.macertsoc.persistance.depot.OutboxM2Depot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.OutboxM2;
import com.g4.macertsoc.securite.UtilisateurCourant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** §10.2 : calendrier des nouvelles tentatives M2 (0 s, 30 s, 1, 2, 5, 10 min, puis 30 min ; 10 au total), ECHEC, relance. */
class ServiceM2NouvellesTentativesTest {

    private static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");

    private final AtomicReference<Instant> maintenant = new AtomicReference<>(T0);
    private final Clock horloge = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return maintenant.get();
        }
    };

    private OutboxM2Depot depot;
    private ClientCertificationS2 s2;
    private ClientRegistreIaS1 s1;
    private ServiceHistorique historique;
    private ChargeurIncident chargeur;
    private ServiceM2 service;
    private Incident incident;
    private OutboxM2 notification;

    @BeforeEach
    void preparer() {
        depot = mock(OutboxM2Depot.class);
        s2 = mock(ClientCertificationS2.class);
        s1 = mock(ClientRegistreIaS1.class);
        historique = mock(ServiceHistorique.class);
        chargeur = mock(ChargeurIncident.class);
        service = new ServiceM2(depot, s2, s1, historique, horloge, mock(PlatformTransactionManager.class), chargeur);

        incident = new Incident("INC-2026-0590", TypeIncident.INCIDENT_IA, "RadioScan", "Erreurs", Gravite.GRAVE,
                OrigineIncident.DECLARATION, "CHU_TETOUAN", "1187", T0, T0, T0.plus(Duration.ofHours(4)), T0);
        incident.setIaId("RADIOSCAN");
        incident.setDateQualification(T0);
        notification = new OutboxM2(incident, "INC-2026-0590", "RADIOSCAN", "CERT-IA-2026-014", null, Gravite.GRAVE,
                "CHU_TETOUAN", T0, "RadioScan", T0);
        when(depot.findById(any())).thenReturn(Optional.of(notification));
        when(depot.findByIncidentId(any())).thenReturn(Optional.of(notification));
        when(depot.findByStatutAndProchaineTentativeLeLessThanEqualOrderByProchaineTentativeLeAsc(any(), any()))
                .thenAnswer(inv -> notification.getStatut() == inv.getArgument(0)
                        && !notification.getProchaineTentativeLe().isAfter(inv.getArgument(1))
                        ? List.of(notification) : List.of());
    }

    @Test
    void conditionsDeM2() {
        assertThat(ServiceM2.estApplicable(TypeIncident.INCIDENT_IA, Gravite.GRAVE, "RADIOSCAN")).isTrue();
        assertThat(ServiceM2.estApplicable(TypeIncident.INCIDENT_IA, Gravite.CRITIQUE, "RADIOSCAN")).isTrue();
        assertThat(ServiceM2.estApplicable(TypeIncident.INCIDENT_IA, Gravite.MOYEN, "RADIOSCAN")).isFalse();
        assertThat(ServiceM2.estApplicable(TypeIncident.INCIDENT_IA, Gravite.GRAVE, " ")).isFalse();
        assertThat(ServiceM2.estApplicable(TypeIncident.FUITE_DONNEES, Gravite.CRITIQUE, "RADIOSCAN")).isFalse();
    }

    @Test
    void dixTentativesSelonLeCalendrierPuisEchecEtRelance() {
        when(s1.lireIa(anyString())).thenReturn(Optional.empty());
        when(s2.envoyerIncident(any())).thenThrow(new ApiException(CodeErreur.S2_INDISPONIBLE, "S2 ne répond pas"));

        List<Duration> attendus = List.of(Duration.ofSeconds(30), Duration.ofMinutes(1), Duration.ofMinutes(2),
                Duration.ofMinutes(5), Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofMinutes(30),
                Duration.ofMinutes(30), Duration.ofMinutes(30));
        for (int k = 0; k < attendus.size(); k++) {
            assertThat(service.envoyerEnAttente()).isEqualTo(1);
            assertThat(notification.getTentatives()).isEqualTo(k + 1);
            assertThat(notification.getStatut()).isEqualTo(StatutNotificationM2.EN_ATTENTE);
            assertThat(Duration.between(maintenant.get(), notification.getProchaineTentativeLe())).isEqualTo(attendus.get(k));
            assertThat(service.envoyerEnAttente()).as("pas avant l'heure").isZero();
            maintenant.set(notification.getProchaineTentativeLe());
        }
        assertThat(service.envoyerEnAttente()).isEqualTo(1);
        assertThat(notification.getTentatives()).isEqualTo(10);
        assertThat(notification.getStatut()).isEqualTo(StatutNotificationM2.ECHEC);
        assertThat(incident.getStatutNotificationM2()).isEqualTo(StatutNotificationM2.ECHEC);
        assertThat(notification.getClasseRisque()).as("S1 muet : classe_risque null").isNull();
        assertThat(service.envoyerEnAttente()).as("plus rien après ECHEC").isZero();

        // Relance manuelle (POST /notifications-m2/renvoi)
        UtilisateurCourant analyste = new UtilisateurCourant("salma", "2210",
                Set.of(com.g4.macertsoc.securite.RolePlateforme.ANALYSTE_CERT), List.of(), null, List.of(), false);
        when(chargeur.chargerPour("INC-2026-0590", analyste)).thenReturn(incident);
        assertThat(service.renvoyer("INC-2026-0590", analyste).statut()).isEqualTo(StatutNotificationM2.EN_ATTENTE);
        assertThat(notification.getTentatives()).isZero();

        when(s1.lireIa("RADIOSCAN")).thenReturn(Optional.of(new InfoIaS1("RADIOSCAN", "RadioScan", "2.1",
                ClasseRisqueIa.ELEVE, "PUBLIEE")));
        org.mockito.Mockito.reset(s2);
        when(s2.envoyerIncident(any())).thenReturn(new AccuseM2("DOS-CERT-2026-077"));
        service.envoyerEnAttente();
        assertThat(notification.getStatut()).isEqualTo(StatutNotificationM2.ACQUITTE);
        assertThat(notification.getReferenceS2()).isEqualTo("DOS-CERT-2026-077");
        assertThat(notification.getClasseRisque()).isEqualTo(ClasseRisqueIa.ELEVE);
        assertThat(incident.getStatutNotificationM2()).isEqualTo(StatutNotificationM2.ACQUITTE);
        assertThatThrownBy(() -> service.renvoyer("INC-2026-0590", analyste))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo(CodeErreur.TRANSITION_INTERDITE);
    }

    @Test
    void nonApplicableSansOutbox() {
        Incident autre = new Incident("INC-2026-0600", TypeIncident.FUITE_DONNEES, "Fuite", "x", Gravite.CRITIQUE,
                OrigineIncident.DECLARATION, "CHU_TETOUAN", "1187", T0, T0, T0.plusSeconds(1800), T0);
        assertThat(service.planifier(autre)).isEqualTo(StatutNotificationM2.NON_APPLICABLE);
        verify(depot, never()).save(any());
    }
}
