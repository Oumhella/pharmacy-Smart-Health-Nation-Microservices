package com.g4.macertsoc.idempotence;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.persistance.depot.CleIdempotenceDepot;
import com.g4.macertsoc.persistance.entite.CleIdempotence;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Service métier d'idempotence (§8.5, D15, T4).
 * <ul>
 *     <li>Clé composite : {@code (appelantSub, Idempotency-Key)} ;</li>
 *     <li>Même clé + même contenu → même réponse rejouée sans nouveau traitement ;</li>
 *     <li>Même clé + contenu différent → {@code 409 CONFLIT_IDEMPOTENCE} ;</li>
 *     <li>Clés conservées 7 jours puis purgées.</li>
 * </ul>
 */
@Service
public class ServiceIdempotence {

    private final CleIdempotenceDepot depot;
    private final Clock horloge;
    private final Duration dureeConservation;

    public ServiceIdempotence(
            CleIdempotenceDepot depot,
            Clock horloge,
            @Value("${macert.idempotence.duree-conservation:P7D}") Duration dureeConservation) {
        this.depot = depot;
        this.horloge = horloge;
        this.dureeConservation = dureeConservation;
    }

    /** Réponse enregistrée prête à être rejouée. */
    public record RejeuIdempotent(int statut, String typeContenu, String corps) {
    }

    /** Empreinte de la requête en cours, conservée jusqu'à la capture de la réponse. */
    public record ContexteIdempotence(
            String appelantSub,
            String cle,
            String methodeHttp,
            String chemin,
            String empreinteRequete) {
    }

    /**
     * Vérifie si la clé d'idempotence existe déjà pour cet appelant.
     * Supprime immédiatement une entrée expirée afin de permettre sa réutilisation après 7 jours.
     *
     * @throws ApiException {@code 409 CONFLIT_IDEMPOTENCE} si la clé existe encore avec une autre empreinte
     */
    @Transactional
    public Optional<RejeuIdempotent> chercherRejeu(String appelantSub, String cle, String empreinteRequete) {
        Optional<CleIdempotence> existante = depot.findByAppelantSubAndCle(appelantSub, cle);
        if (existante.isEmpty()) {
            return Optional.empty();
        }
        CleIdempotence entite = existante.get();
        Instant maintenant = horloge.instant();
        if (!entite.getExpireLe().isAfter(maintenant)) {
            depot.delete(entite);
            depot.flush();
            return Optional.empty();
        }
        if (!entite.getEmpreinteRequete().equals(empreinteRequete)) {
            throw new ApiException(
                    CodeErreur.CONFLIT_IDEMPOTENCE,
                    "Cette clé Idempotency-Key a déjà été utilisée avec un contenu différent.");
        }
        return Optional.of(new RejeuIdempotent(
                entite.getStatutReponse(),
                entite.getTypeContenuReponse(),
                entite.getCorpsReponse()));
    }

    /**
     * Enregistre la réponse 2xx produite pour une nouvelle clé d'idempotence.
     * En cas de concurrence exacte sur la même clé, vérifie la cohérence de l'empreinte.
     */
    @Transactional
    public void enregistrerReponse(ContexteIdempotence contexte, int statut, String typeContenu, String corps) {
        Instant maintenant = horloge.instant();
        Instant expiration = maintenant.plus(dureeConservation);
        String typeNormalise = (typeContenu == null || typeContenu.isBlank()) ? "application/json" : typeContenu;
        String cheminBorne = contexte.chemin().length() > 255
                ? contexte.chemin().substring(0, 255)
                : contexte.chemin();

        try {
            depot.saveAndFlush(new CleIdempotence(
                    contexte.appelantSub(),
                    contexte.cle(),
                    contexte.methodeHttp(),
                    cheminBorne,
                    contexte.empreinteRequete(),
                    statut,
                    corps,
                    typeNormalise,
                    maintenant,
                    expiration));
        } catch (DataIntegrityViolationException conflitConcurrent) {
            CleIdempotence gagnante = depot.findByAppelantSubAndCle(contexte.appelantSub(), contexte.cle())
                    .orElseThrow(() -> conflitConcurrent);
            if (!gagnante.getEmpreinteRequete().equals(contexte.empreinteRequete())) {
                throw new ApiException(
                        CodeErreur.CONFLIT_IDEMPOTENCE,
                        "Cette clé Idempotency-Key a déjà été utilisée avec un contenu différent.");
            }
        }
    }

    /** Supprime toutes les clés dont la date d'expiration est dépassée (§8.5 : 7 jours). */
    @Transactional
    public long purgerClesExpirees() {
        return depot.deleteByExpireLeBefore(horloge.instant());
    }

    /** Calcule l'empreinte SHA-256 hexadécimale (64 caractères) des octets fournis. */
    public static String sha256Hex(byte[] donnees) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(donnees));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algorithme SHA-256 indisponible.", e);
        }
    }

    public static String sha256Hex(String texte) {
        return sha256Hex(texte.getBytes(StandardCharsets.UTF_8));
    }
}

