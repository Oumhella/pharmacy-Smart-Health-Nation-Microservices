package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.chercheur.ChercheurRequest;
import com.g3.msrecherche.dto.chercheur.ChercheurResponse;
import com.g3.msrecherche.entity.Chercheur;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.ChercheurRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ChercheurService {

    private static final long TAILLE_MAX_OCTETS = 5 * 1024 * 1024; // 5 Mo
    private static final Set<String> TYPES_AUTORISES = Set.of(
            "application/pdf", "image/jpeg", "image/png"
    );

    private final ChercheurRepository repository;
    private final String uploadDir;

    public ChercheurService(ChercheurRepository repository,
                            @Value("${recherche.upload.dir:uploads/justificatifs}") String uploadDir) {
        this.repository = repository;
        this.uploadDir = uploadDir;
    }

    public ChercheurResponse getMonProfil(String uid) {
        Chercheur chercheur = repository.findById(uid)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Profil introuvable : complétez votre profil professionnel."));
        return ChercheurResponse.from(chercheur);
    }

    @Transactional
    public ChercheurResponse creerOuMettreAJourProfil(String uid, ChercheurRequest request) {
        Chercheur chercheur = repository.findById(uid).orElse(new Chercheur());
        chercheur.setUid(uid);
        remplir(chercheur, request);
        return ChercheurResponse.from(repository.save(chercheur));
    }

    /**
     * Upload du justificatif de diplôme.
     * Types acceptés : PDF, JPEG, PNG. Taille max : 5 Mo.
     */
    @Transactional
    public ChercheurResponse uploadJustificatif(String uid, MultipartFile fichier) throws IOException {
        Chercheur chercheur = repository.findById(uid)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Créez d'abord votre profil avant d'uploader un justificatif."));

        // Validation type et taille
        String contentType = fichier.getContentType();
        if (contentType == null || !TYPES_AUTORISES.contains(contentType)) {
            throw new IllegalArgumentException("Type de fichier non autorisé. Formats acceptés : PDF, JPEG, PNG.");
        }
        if (fichier.getSize() > TAILLE_MAX_OCTETS) {
            throw new IllegalArgumentException("Le fichier dépasse la taille maximale de 5 Mo.");
        }

        // Stockage avec nom unique pour éviter les collisions
        Path dossier = Paths.get(uploadDir, uid);
        Files.createDirectories(dossier);

        String extension = fichier.getOriginalFilename() != null
                && fichier.getOriginalFilename().contains(".")
                ? fichier.getOriginalFilename().substring(fichier.getOriginalFilename().lastIndexOf('.'))
                : ".bin";
        String nomFichier = UUID.randomUUID() + extension;
        Path destination = dossier.resolve(nomFichier);
        Files.copy(fichier.getInputStream(), destination, StandardCopyOption.REPLACE_EXISTING);

        // Supprimer l'ancien fichier si présent
        if (chercheur.getJustificatifChemin() != null) {
            try { Files.deleteIfExists(Paths.get(chercheur.getJustificatifChemin())); } catch (IOException ignored) {}
        }

        chercheur.setJustificatifNom(fichier.getOriginalFilename());
        chercheur.setJustificatifChemin(destination.toString());
        return ChercheurResponse.from(repository.save(chercheur));
    }

    private void remplir(Chercheur chercheur, ChercheurRequest request) {
        chercheur.setOrganisme(request.organisme().strip());
        chercheur.setFonction(request.fonction().strip());
        chercheur.setSpecialite(nettoyer(request.specialite()));
        chercheur.setDiplome(nettoyer(request.diplome()));
        chercheur.setOrcid(nettoyer(request.orcid()));
        chercheur.setTelephone(nettoyer(request.telephone()));
        chercheur.setLienPublications(nettoyer(request.lienPublications()));
    }

    private static String nettoyer(String valeur) {
        if (valeur == null || valeur.isBlank()) return null;
        return valeur.strip();
    }
}
