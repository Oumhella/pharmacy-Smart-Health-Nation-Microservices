package com.g3.msrecherche.controller;

import com.g3.msrecherche.dto.chercheur.ChercheurRequest;
import com.g3.msrecherche.dto.chercheur.ChercheurResponse;
import com.g3.msrecherche.security.CurrentUser;
import com.g3.msrecherche.service.ChercheurService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/recherche/profil")
@PreAuthorize("hasRole('CHERCHEUR')")
@Tag(name = "Profil chercheur", description = "Profil professionnel du chercheur authentifié")
public class ChercheurController {

    private final ChercheurService service;
    private final CurrentUser currentUser;

    public ChercheurController(ChercheurService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping
    @Operation(summary = "Récupérer mon profil",
            description = "404 si le profil n'a pas encore été créé : afficher le formulaire.")
    @ApiResponse(responseCode = "200", description = "Profil trouvé")
    @ApiResponse(responseCode = "404", description = "Profil inexistant — première connexion")
    public ChercheurResponse getMonProfil() {
        return service.getMonProfil(currentUser.id());
    }

    @PutMapping
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Créer ou mettre à jour mon profil",
            description = "Idempotent : crée à la première connexion, met à jour ensuite.")
    @ApiResponse(responseCode = "200", description = "Profil enregistré")
    @ApiResponse(responseCode = "400", description = "Corps invalide (organisme ou fonction manquants, format ORCID/téléphone incorrect)")
    public ChercheurResponse enregistrerProfil(@Valid @RequestBody ChercheurRequest request) {
        return service.creerOuMettreAJourProfil(currentUser.id(), request);
    }

    @PostMapping(value = "/justificatif", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Uploader le justificatif de diplôme",
            description = "Formats acceptés : PDF, JPEG, PNG. Taille maximale : 5 Mo.")
    @ApiResponse(responseCode = "200", description = "Justificatif enregistré")
    @ApiResponse(responseCode = "400", description = "Type ou taille de fichier non autorisé")
    @ApiResponse(responseCode = "404", description = "Profil introuvable — créez d'abord votre profil")
    public ChercheurResponse uploadJustificatif(
            @RequestParam("fichier") MultipartFile fichier) throws IOException {
        return service.uploadJustificatif(currentUser.id(), fichier);
    }
}
