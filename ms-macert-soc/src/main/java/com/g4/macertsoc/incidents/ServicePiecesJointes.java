package com.g4.macertsoc.incidents;

import com.g4.macertsoc.commun.Identifiants;
import com.g4.macertsoc.config.OptionsMetier;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.MachineEtatsIncident;
import com.g4.macertsoc.persistance.depot.PieceJointeDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.PieceJointe;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.PieceJointeVue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pièces jointes d'un incident (§9.8, T23) : 20 Mo par fichier, 10 fichiers par incident, extensions
 * {@code pdf png jpg jpeg txt log csv}. Le contenu est stocké <b>hors base</b> (répertoire
 * {@code macert.metier.dossier-pieces-jointes}) avec son empreinte SHA-256, revérifiée à chaque lecture.
 * Le type de contenu est déduit de l'extension et contrôlé par la signature du fichier : jamais celui
 * annoncé par le navigateur.
 */
@Service
public class ServicePiecesJointes {

    public static final long TAILLE_MAX = 20L * 1024 * 1024;
    public static final int NOMBRE_MAX = 10;
    static final Map<String, String> TYPES = Map.of(
            "pdf", "application/pdf",
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "txt", "text/plain",
            "log", "text/plain",
            "csv", "text/csv");

    private static final Logger log = LoggerFactory.getLogger(ServicePiecesJointes.class);

    private final ChargeurIncident chargeur;
    private final PieceJointeDepot depot;
    private final Identifiants identifiants;
    private final ServiceHistorique historique;
    private final Clock horloge;
    private final Path racine;

    public ServicePiecesJointes(ChargeurIncident chargeur, PieceJointeDepot depot, Identifiants identifiants,
                                ServiceHistorique historique, Clock horloge, OptionsMetier options) {
        this.chargeur = chargeur;
        this.depot = depot;
        this.identifiants = identifiants;
        this.historique = historique;
        this.horloge = horloge;
        this.racine = Path.of(options.dossierPiecesJointes()).toAbsolutePath().normalize();
    }

    /** Contenu à renvoyer au navigateur. */
    public record Fichier(String nom, String typeContenu, byte[] contenu) {
    }

    @Transactional
    public PieceJointeVue ajouter(String numero, MultipartFile fichier, UtilisateurCourant u) {
        Incident i = chargeur.chargerPour(numero, u);
        MachineEtatsIncident.exigerNonTermine(i.getStatut());
        if (fichier == null || fichier.isEmpty()) {
            throw ApiException.validation("fichier", "Fichier obligatoire et non vide.");
        }
        if (fichier.getSize() > TAILLE_MAX) {
            throw new ApiException(CodeErreur.CONTENU_TROP_VOLUMINEUX, "Fichier trop volumineux : 20 Mo maximum.");
        }
        String nom = nomAffichable(fichier.getOriginalFilename());
        String extension = extension(nom);
        if (!TYPES.containsKey(extension)) {
            throw ApiException.validation("fichier", "Extensions acceptées : pdf, png, jpg, jpeg, txt, log, csv.");
        }
        if (depot.countByIncidentId(i.getId()) >= NOMBRE_MAX) {
            throw ApiException.validation("fichier", "10 pièces jointes au maximum par incident.");
        }

        String identifiant = identifiants.pieceJointe(i.getNumero());
        String cle = i.getNumero() + "/" + identifiant + "." + extension;
        Path cible = chemin(cle);
        String sha256;
        long taille;
        try {
            Files.createDirectories(cible.getParent());
            Path temporaire = Files.createTempFile(cible.getParent(), identifiant, ".part");
            try {
                MessageDigest md = sha256();
                try (InputStream in = new DigestInputStream(fichier.getInputStream(), md);
                     OutputStream out = Files.newOutputStream(temporaire)) {
                    taille = in.transferTo(out);
                }
                if (taille == 0 || taille > TAILLE_MAX) {
                    throw ApiException.validation("fichier", "Fichier vide ou de plus de 20 Mo.");
                }
                verifierSignature(temporaire, extension);
                sha256 = HexFormat.of().formatHex(md.digest());
                Files.move(temporaire, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporaire);
            }
        } catch (IOException e) {
            log.error("Écriture de la pièce jointe {} impossible : {}", identifiant, e.getClass().getSimpleName());
            throw new ApiException(CodeErreur.ERREUR_INTERNE, "Enregistrement du fichier impossible.");
        }
        supprimerSiAnnulation(cible);

        PieceJointe pj = depot.save(new PieceJointe(identifiant, i, nom, TYPES.get(extension), extension, taille,
                sha256, cle, u.uid(), horloge.instant()));
        historique.enregistrerAction(i, u, "Pièce jointe ajoutée : " + nom + " (" + identifiant + ")");
        return PieceJointeVue.de(pj);
    }

    @Transactional(readOnly = true)
    public List<PieceJointeVue> lister(String numero, UtilisateurCourant u) {
        Incident i = chargeur.chargerPour(numero, u);
        return depot.findByIncidentIdOrderByAjouteeLeAsc(i.getId()).stream().map(PieceJointeVue::de).toList();
    }

    @Transactional(readOnly = true)
    public Fichier lire(String identifiant, UtilisateurCourant u) {
        PieceJointe pj = depot.findByIdentifiant(identifiant)
                .orElseThrow(() -> new ApiException(CodeErreur.RESSOURCE_INCONNUE, "Pièce jointe inconnue : " + identifiant + "."));
        Incident i = pj.getIncident();
        try {
            chargeur.chargerPour(i.getNumero(), u);
        } catch (ApiException horsPerimetre) {
            throw new ApiException(CodeErreur.RESSOURCE_INCONNUE, "Pièce jointe inconnue : " + identifiant + ".");
        }
        try {
            byte[] contenu = Files.readAllBytes(chemin(pj.getCleStockage()));
            String empreinte = HexFormat.of().formatHex(sha256().digest(contenu));
            if (!empreinte.equals(pj.getSha256())) {
                log.error("Empreinte SHA-256 différente pour la pièce jointe {}", identifiant);
                throw new ApiException(CodeErreur.ERREUR_INTERNE, "Le fichier stocké a été altéré : lecture refusée.");
            }
            return new Fichier(pj.getNomFichier(), pj.getTypeContenu(), contenu);
        } catch (IOException e) {
            log.error("Lecture de la pièce jointe {} impossible : {}", identifiant, e.getClass().getSimpleName());
            throw new ApiException(CodeErreur.ERREUR_INTERNE, "Fichier introuvable dans le stockage.");
        }
    }

    /* ------------------------------------------------------------------ outils */

    private Path chemin(String cle) {
        Path p = racine.resolve(cle).normalize();
        if (!p.startsWith(racine)) {
            throw new ApiException(CodeErreur.ERREUR_INTERNE, "Clé de stockage invalide.");
        }
        return p;
    }

    /** Un fichier écrit puis une transaction annulée : le fichier est supprimé, rien n'est orphelin. */
    private static void supprimerSiAnnulation(Path cible) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int statut) {
                if (statut != STATUS_COMMITTED) {
                    try {
                        Files.deleteIfExists(cible);
                    } catch (IOException ignore) {
                        log.warn("Suppression d'un fichier orphelin impossible");
                    }
                }
            }
        });
    }

    /** Nom sans chemin ni caractère de contrôle, 255 caractères au plus. */
    static String nomAffichable(String original) {
        String nom = original == null ? "" : original.replace('\\', '/');
        nom = nom.substring(nom.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").trim();
        if (nom.isEmpty()) {
            throw ApiException.validation("fichier", "Nom de fichier manquant.");
        }
        if (nom.length() > 255) {
            String ext = extension(nom);
            nom = nom.substring(0, 254 - ext.length()) + "." + ext;
        }
        return nom;
    }

    static String extension(String nom) {
        int point = nom.lastIndexOf('.');
        return point < 0 ? "" : nom.substring(point + 1).toLowerCase(Locale.ROOT);
    }

    /** Le contenu doit correspondre à l'extension (un exécutable renommé en .pdf est refusé). */
    private static void verifierSignature(Path fichier, String extension) throws IOException {
        byte[] debut;
        try (InputStream in = Files.newInputStream(fichier)) {
            debut = in.readNBytes(8192);
        }
        boolean ok = switch (extension) {
            case "pdf" -> commencePar(debut, new byte[]{'%', 'P', 'D', 'F', '-'});
            case "png" -> commencePar(debut, new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
            case "jpg", "jpeg" -> commencePar(debut, new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
            default -> !contientOctetNul(debut);
        };
        if (!ok) {
            throw ApiException.validation("fichier",
                    "Le contenu du fichier ne correspond pas à son extension (" + extension + ").");
        }
    }

    private static boolean commencePar(byte[] donnees, byte[] signature) {
        return donnees.length >= signature.length
                && Arrays.equals(Arrays.copyOf(donnees, signature.length), signature);
    }

    private static boolean contientOctetNul(byte[] donnees) {
        for (byte b : donnees) {
            if (b == 0) {
                return true;
            }
        }
        return false;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
