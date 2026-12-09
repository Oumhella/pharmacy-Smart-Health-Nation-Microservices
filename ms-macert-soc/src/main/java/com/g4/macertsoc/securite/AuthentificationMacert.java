package com.g4.macertsoc.securite;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collection;

/** Authentification issue d'un jeton G1 vérifié, enrichie de l'{@link UtilisateurCourant} calculé une seule fois. */
public class AuthentificationMacert extends JwtAuthenticationToken {

    private final transient UtilisateurCourant utilisateur;

    public AuthentificationMacert(Jwt jwt, Collection<? extends GrantedAuthority> autorites, UtilisateurCourant utilisateur) {
        super(jwt, autorites, utilisateur.sub());
        this.utilisateur = utilisateur;
    }

    public UtilisateurCourant getUtilisateur() {
        return utilisateur;
    }
}
