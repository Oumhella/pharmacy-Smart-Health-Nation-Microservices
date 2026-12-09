package com.g4.macertsoc.admin;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.integration.ClientComptesG1;
import com.g4.macertsoc.persistance.depot.ReferentDepot;
import com.g4.macertsoc.persistance.depot.SourceAutoriseeDepot;
import com.g4.macertsoc.persistance.entite.Referent;
import com.g4.macertsoc.persistance.entite.SourceAutorisee;
import com.g4.macertsoc.securite.UtilisateurCourant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * T28 · Administration de S3 par le {@code SUPER_ADMIN} : référents des services (D8, D23) et sources
 * autorisées de la porte commune (§11.4). Un référent n'est enregistré qu'après vérification de son compte
 * chez G1 ; S3 ne garde que son {@code uid}.
 */
@Service
public class ServiceAdministration {

    private static final Logger log = LoggerFactory.getLogger(ServiceAdministration.class);

    private final ReferentDepot referents;
    private final SourceAutoriseeDepot sources;
    private final ClientComptesG1 comptes;
    private final Clock horloge;

    public ServiceAdministration(ReferentDepot referents, SourceAutoriseeDepot sources, ClientComptesG1 comptes,
                                 Clock horloge) {
        this.referents = referents;
        this.sources = sources;
        this.comptes = comptes;
        this.horloge = horloge;
    }

    public record NouveauReferent(
            @NotBlank(message = "Obligatoire.") @Size(max = 64, message = "64 caractères maximum.") String uid,
            @NotNull(message = "Obligatoire.") GroupePlateforme groupe,
            @NotBlank(message = "Obligatoire.")
            @Pattern(regexp = "^[a-z0-9][a-z0-9-]{1,63}$", message = "Nom de service attendu (ex. ms-identite-ins).")
            String service,
            Boolean suppleant) {
    }

    /** {@code nom} n'est pas conservé par S3 (D23) : {@code null}, le front l'obtient de G1. */
    public record ReferentVue(String uid, String nom, GroupePlateforme groupe, String service, boolean suppleant,
                              Instant creeLe, String creePar) {

        static ReferentVue de(Referent r) {
            return new ReferentVue(r.getUid(), null, r.getGroupe(), r.getService(), r.isSuppleant(), r.getCreeLe(),
                    r.getCreeParUid());
        }
    }

    public record ModificationSource(
            @NotNull(message = "Obligatoire (true ou false).") Boolean active,
            GroupePlateforme groupe,
            Set<TypeEvenement> typesAutorises) {
    }

    public record SourceVue(String service, GroupePlateforme groupe, boolean active, Set<TypeEvenement> typesAutorises,
                            Instant derniereAlerte) {

        static SourceVue de(SourceAutorisee s) {
            return new SourceVue(s.getService(), s.getGroupe(), s.isActive(), new TreeSet<>(s.typesAutorises()),
                    s.getDerniereAlerte());
        }
    }

    /* ------------------------------------------------------------------ référents */

    @Transactional(readOnly = true)
    public List<ReferentVue> listerReferents() {
        return referents.findAllByOrderByGroupeAscServiceAscSuppleantAsc().stream().map(ReferentVue::de).toList();
    }

    @Transactional
    public ReferentVue ajouterReferent(NouveauReferent d, UtilisateurCourant admin) {
        String uid = d.uid().trim();
        String service = d.service().trim();
        if (referents.findByUidAndService(uid, service).isPresent()) {
            throw ApiException.validation("uid", "Ce compte est déjà référent de " + service + ".");
        }
        // D23 : le compte doit exister et être ACTIF chez G1 (502 IDENTITE_INDISPONIBLE si G1 ne répond pas)
        var compte = comptes.lireCompte(uid);
        if (compte.isEmpty()) {
            throw ApiException.validation("uid", "Compte inconnu chez G1.");
        }
        if (!compte.get().estActif()) {
            throw ApiException.validation("uid", "Le compte n'est pas ACTIF chez G1.");
        }
        Referent r = referents.save(new Referent(uid, d.groupe(), service, Boolean.TRUE.equals(d.suppleant()),
                admin.uid(), horloge.instant()));
        log.info("Référent {} enregistré pour {} par {}", uid, service, admin.uid());
        return ReferentVue.de(r);
    }

    /** Retire le compte de tous ses services, ou d'un seul si {@code service} est donné. */
    @Transactional
    public void retirerReferent(String uid, String service, UtilisateurCourant admin) {
        List<Referent> aRetirer = referents.findByUid(uid).stream()
                .filter(r -> service == null || service.isBlank() || r.getService().equals(service.trim()))
                .toList();
        if (aRetirer.isEmpty()) {
            throw new ApiException(CodeErreur.RESSOURCE_INCONNUE, "Référent inconnu : " + uid + ".");
        }
        referents.deleteAll(aRetirer);
        log.info("Référent {} retiré ({} service(s)) par {}", uid, aRetirer.size(), admin.uid());
    }

    /* ------------------------------------------------------------------ sources */

    @Transactional(readOnly = true)
    public List<SourceVue> listerSources() {
        return sources.findAllByOrderByGroupeAscServiceAsc().stream().map(SourceVue::de).toList();
    }

    /** Active ou désactive une source, change ses types ; crée une nouvelle source si groupe et types sont donnés. */
    @Transactional
    public SourceVue modifierSource(String service, ModificationSource d, UtilisateurCourant admin) {
        Instant maintenant = horloge.instant();
        if (d.typesAutorises() != null && d.typesAutorises().isEmpty()) {
            throw ApiException.validation("types_autorises", "Au moins un type, ou champ absent.");
        }
        SourceAutorisee s = sources.findByService(service).orElse(null);
        if (s == null) {
            if (d.groupe() == null || d.typesAutorises() == null
                    || !service.matches("^[a-z0-9][a-z0-9-]{1,63}$")) {
                throw new ApiException(CodeErreur.RESSOURCE_INCONNUE, "Source inconnue : " + service
                        + ". Pour la créer, donnez groupe et types_autorises.");
            }
            s = sources.save(new SourceAutorisee(service, d.groupe(), d.active(), d.typesAutorises(), maintenant));
            log.info("Source {} créée par {}", service, admin.uid());
            return SourceVue.de(s);
        }
        if (d.groupe() != null && d.groupe() != s.getGroupe()) {
            throw ApiException.validation("groupe", "Le groupe d'une source existante ne change pas.");
        }
        s.setActive(d.active());
        if (d.typesAutorises() != null) {
            s.setTypesAutorises(d.typesAutorises());
        }
        s.setModifieLe(maintenant);
        log.info("Source {} modifiée par {} (active={})", service, admin.uid(), d.active());
        return SourceVue.de(s);
    }
}
