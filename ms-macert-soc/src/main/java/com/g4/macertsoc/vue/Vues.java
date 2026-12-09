package com.g4.macertsoc.vue;

import com.g4.macertsoc.historique.EntreeHistorique;
import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.DecisionS2;
import com.g4.macertsoc.incident.DestinataireType;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.persistance.AccesM4;
import com.g4.macertsoc.persistance.entite.AuditM4;
import com.g4.macertsoc.persistance.entite.DecisionS2Recue;
import com.g4.macertsoc.persistance.entite.EvenementSecurite;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.MessageIncident;
import com.g4.macertsoc.persistance.entite.OutboxM2;
import com.g4.macertsoc.persistance.entite.PieceJointe;
import com.g4.macertsoc.persistance.entite.Recommandation;

import java.time.Instant;
import java.util.List;

/**
 * Réponses de l'API (JSON en snake_case, §8.3). Les formes suivent le contrat v2.3 et les types
 * de la maquette ({@code ui/src/api.ts}), base du front définitif (T29, T30).
 */
public final class Vues {

    private Vues() {
    }

    /** Liste {@code GET /incidents}. */
    public record IncidentResume(
            String numero, TypeIncident type, String titre, Gravite gravite, StatutIncident statut,
            String etablissementId, OrigineIncident origine, Instant dateDeclaration,
            Instant echeanceQualification, boolean enRetard, String analyste,
            StatutNotificationM2 notificationM2) {

        public static IncidentResume de(Incident i, Instant maintenant) {
            return new IncidentResume(i.getNumero(), i.getType(), i.getTitre(), i.getGravite(), i.getStatut(),
                    i.getEtablissementId(), i.getOrigine(), i.getDateDeclaration(), i.getEcheanceQualification(),
                    Vues.enRetard(i, maintenant), i.getAnalysteUid(), i.getStatutNotificationM2());
        }
    }

    /** F5 : en retard si le drapeau est posé, ou si l'incident est encore DECLARE après son échéance. */
    public static boolean enRetard(Incident i, Instant maintenant) {
        return i.isEnRetard()
                || (i.getStatut() == StatutIncident.DECLARE && maintenant.isAfter(i.getEcheanceQualification()));
    }

    /** Détail {@code GET /incidents/{numero}}. */
    public record IncidentDetail(
            String numero, TypeIncident type, String titre, String description, Gravite gravite,
            Gravite graviteEstimee, StatutIncident statut, String etablissementId, OrigineIncident origine,
            String declarant, Instant dateDetection, Instant dateDeclaration, Instant echeanceQualification,
            boolean enRetard, Instant dateQualification, String analyste, String iaId, String certificatId,
            String perimetre, String compteUid, String cible, String justification,
            List<String> evenements, NotificationM2Vue notificationM2, DecisionS2 decisionS2,
            List<DecisionS2Vue> decisionsS2, List<EntreeHistorique> historique, List<MessageVue> messages,
            List<AuditVue> audits, List<PieceJointeVue> piecesJointes, List<RecommandationVue> recommandations,
            ClotureVue cloture) {
    }

    public record NotificationM2Vue(
            StatutNotificationM2 statut, int tentatives, String referenceS2, Instant derniereTentative,
            Instant prochaineTentative, ClasseRisqueIa classeRisque, String dernierErreur) {

        public static NotificationM2Vue nonApplicable() {
            return new NotificationM2Vue(StatutNotificationM2.NON_APPLICABLE, 0, null, null, null, null, null);
        }

        public static NotificationM2Vue de(OutboxM2 o) {
            boolean enAttente = o.getStatut() == StatutNotificationM2.EN_ATTENTE;
            return new NotificationM2Vue(o.getStatut(), o.getTentatives(), o.getReferenceS2(),
                    o.getDerniereTentativeLe(), enAttente ? o.getProchaineTentativeLe() : null,
                    o.getClasseRisque(), o.getDernierErreur());
        }
    }

    public record DecisionS2Vue(String referenceS2, DecisionS2 decision, Instant dateDecision, String commentaire,
                                Instant recueLe) {

        public static DecisionS2Vue de(DecisionS2Recue d) {
            return new DecisionS2Vue(d.getReferenceS2(), d.getDecision(), d.getDateDecision(), d.getCommentaire(),
                    d.getRecueLe());
        }
    }

    /** Message entre le RSSI et l'analyste (F9). */
    public record MessageVue(String auteur, String role, String contenu, Instant date) {

        public static MessageVue de(MessageIncident m) {
            return new MessageVue(m.getAuteurUid(), m.getRoleAuteur().name(), m.getContenu(), m.getCreeLe());
        }
    }

    public record AccesVue(Instant date, String action, String dossierRef, String etablissementId, String ip) {

        public static AccesVue de(AccesM4 a) {
            return new AccesVue(a.date(), a.action(), a.dossierRef(), a.etablissementId(), a.ip());
        }
    }

    /** Enquête M4 (F7). */
    public record AuditVue(String auditId, String compteUid, Instant debut, Instant fin, String motif,
                           String lancePar, Instant lanceLe, int nbResultats, List<AccesVue> acces) {

        public static AuditVue de(AuditM4 a) {
            return new AuditVue(a.getAuditId(), a.getCompteUid(), a.getDebut(), a.getFin(), a.getMotif(),
                    a.getLanceParUid(), a.getLanceLe(), a.getNbResultats(),
                    a.getAcces().stream().map(AccesVue::de).toList());
        }
    }

    public record PieceJointeVue(String id, String nom, long tailleKo, String typeContenu, String sha256,
                                 String ajouteePar, Instant ajouteeLe) {

        public static PieceJointeVue de(PieceJointe p) {
            return new PieceJointeVue(p.getIdentifiant(), p.getNomFichier(), Math.max(1, (p.getTailleOctets() + 1023) / 1024),
                    p.getTypeContenu(), p.getSha256(), p.getAjouteeParUid(), p.getAjouteeLe());
        }
    }

    public record ClotureVue(String causeRacine, String mesures, String lecons, Boolean notificationCndp,
                             Boolean signalementMacertNational, Instant dateCloture) {

        public static ClotureVue de(Incident i) {
            if (i.getStatut() != StatutIncident.CLOS) {
                return null;
            }
            return new ClotureVue(i.getCauseRacine(), i.getMesures(), i.getLecons(), i.getNotificationCndp(),
                    i.getSignalementMacertNational(), i.getDateCloture());
        }
    }

    /** Recommandation (§12.3) : liste et détail ; {@code commentaire}, {@code confirme_par}, {@code confirme_le} au détail. */
    public record RecommandationVue(
            String id, String incidentNumero, Gravite gravite, DestinataireType destinataireType,
            GroupePlateforme groupe, String service, String etablissementId, String action, String contexte,
            Instant echeance, StatutRecommandation statut, boolean enRetard, Instant creeLe, String creePar,
            String commentaire, String confirmePar, Instant confirmeLe) {

        public static RecommandationVue de(Recommandation r, Instant maintenant) {
            boolean retard = r.getStatut() == StatutRecommandation.A_FAIRE && maintenant.isAfter(r.getEcheance());
            return new RecommandationVue(r.getIdentifiant(), r.getIncident().getNumero(),
                    r.getIncident().getGravite(), r.getDestinataireType(), r.getGroupe(), r.getService(),
                    r.getEtablissementId(), r.getAction(), r.getContexte(), r.getEcheance(), r.getStatut(), retard,
                    r.getCreeLe(), r.getCreeParUid(), r.getCommentaire(), r.getConfirmeParUid(), r.getConfirmeLe());
        }
    }

    /** Alerte de la porte commune, vue par l'analyste (§11). */
    public record EvenementVue(
            String evenementId, String source, TypeEvenement type, Gravite graviteEstimee, Instant dateDetection,
            Instant recuLe, String compteUid, String etablissementId, String cible, String description,
            List<String> references, String incidentId, StatutIncident statutIncident, boolean regroupe) {

        public static EvenementVue de(EvenementSecurite e) {
            return new EvenementVue(e.getEvenementId(), e.getSource(), e.getType(), e.getGraviteEstimee(),
                    e.getDateDetection(), e.getRecuLe(), e.getCompteUid(), e.getEtablissementId(), e.getCible(),
                    e.getDescription(), e.getReferences(), e.getIncident().getNumero(),
                    e.getIncident().getStatut(), e.isRegroupe());
        }
    }

    /** Suivi d'une alerte par sa source (§11.3) : elle ne voit pas le reste de l'incident. */
    public record SuiviEvenement(String evenementId, String source, TypeEvenement type, Instant recuLe,
                                 String incidentId, StatutIncident statutIncident) {

        public static SuiviEvenement de(EvenementSecurite e) {
            return new SuiviEvenement(e.getEvenementId(), e.getSource(), e.getType(), e.getRecuLe(),
                    e.getIncident().getNumero(), e.getIncident().getStatut());
        }
    }
}
