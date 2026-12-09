package com.g4.macertsoc.securite;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Transforme un jeton G1 déjà vérifié (signature JWKS, {@code iss}, {@code aud}, {@code exp}) en
 * {@link AuthentificationMacert}.
 * <ul>
 *     <li>jeton d'utilisateur (claim {@code uid} présente) : {@code ROLE_<rôle>} pour chaque rôle de la claim
 *     {@code roles}, plus {@code ROLE_REFERENT} si l'uid est enregistré comme référent ;</li>
 *     <li>jeton {@code client_credentials} (pas d'{@code uid} ni de {@code roles}) : {@code ROLE_SERVICE} ;
 *     le {@code sub} est le nom du service appelant.</li>
 * </ul>
 */
public class ConvertisseurJeton implements Converter<Jwt, AbstractAuthenticationToken> {

    static final String CLAIM_ROLES = "roles";
    static final String CLAIM_UID = "uid";
    static final String CLAIM_ETABLISSEMENTS = "etablissements";
    static final String CLAIM_ETABLISSEMENT_ACTIF = "etablissement_actif";

    private final AnnuaireReferents annuaire;

    public ConvertisseurJeton(AnnuaireReferents annuaire) {
        this.annuaire = annuaire;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        UtilisateurCourant utilisateur = utilisateur(jwt);
        List<GrantedAuthority> autorites = new ArrayList<>();
        if (utilisateur.service()) {
            autorites.add(autorite(Autorites.SERVICE));
        } else {
            utilisateur.roles().forEach(r -> autorites.add(autorite(r.name())));
            if (utilisateur.estReferent()) {
                autorites.add(autorite(Autorites.REFERENT));
            }
        }
        // Scopes de service (claim scope, chaîne séparée par des espaces ou liste) : SCOPE_stats.read pour /stats (D22)
        scopes(jwt).forEach(s -> autorites.add(new SimpleGrantedAuthority("SCOPE_" + s)));
        return new AuthentificationMacert(jwt, autorites, utilisateur);
    }

    UtilisateurCourant utilisateur(Jwt jwt) {
        String uid = jwt.getClaimAsString(CLAIM_UID);
        Set<RolePlateforme> roles = roles(jwt);
        boolean service = (uid == null || uid.isBlank()) && roles.isEmpty();
        List<ServiceReferent> referent = service || uid == null ? List.of() : annuaire.servicesDe(uid);
        List<String> etablissements = liste(jwt.getClaim(CLAIM_ETABLISSEMENTS));
        return new UtilisateurCourant(
                jwt.getSubject(),
                service ? null : uid,
                roles,
                etablissements,
                jwt.getClaimAsString(CLAIM_ETABLISSEMENT_ACTIF),
                referent == null ? List.of() : referent,
                service);
    }

    /** La claim {@code roles} est une liste chez G1 ; une chaîne seule est aussi acceptée. Rôle inconnu ignoré. */
    private static Set<RolePlateforme> roles(Jwt jwt) {
        Set<RolePlateforme> roles = EnumSet.noneOf(RolePlateforme.class);
        liste(jwt.getClaim(CLAIM_ROLES)).forEach(r -> RolePlateforme.lire(r).ifPresent(roles::add));
        return roles;
    }

    private static List<String> liste(Object claim) {
        if (claim instanceof Collection<?> valeurs) {
            return valeurs.stream().filter(v -> v != null).map(Object::toString).toList();
        }
        if (claim instanceof String valeur && !valeur.isBlank()) {
            return List.of(valeur);
        }
        return List.of();
    }

    private static List<String> scopes(Jwt jwt) {
        Object brut = jwt.getClaims().get("scope");
        if (brut == null) {
            brut = jwt.getClaims().get("scp");
        }
        if (brut instanceof String texte) {
            return List.of(texte.trim().split("\\s+")).stream().filter(s -> !s.isBlank()).toList();
        }
        if (brut instanceof Collection<?> liste) {
            return liste.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private static SimpleGrantedAuthority autorite(String nom) {
        return new SimpleGrantedAuthority(Autorites.PREFIXE + nom);
    }
}
