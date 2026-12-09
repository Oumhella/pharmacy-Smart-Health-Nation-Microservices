package com.g4.macertsoc.securite;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Injecte l'{@link UtilisateurCourant} dans les méthodes de contrôleur qui le déclarent en paramètre. */
public class ResolveurUtilisateurCourant implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return UtilisateurCourant.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        return courant();
    }

    /** Utilisateur de la requête en cours ; 401 si la requête n'est pas authentifiée. */
    public static UtilisateurCourant courant() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a instanceof AuthentificationMacert m) {
            return m.getUtilisateur();
        }
        throw new ApiException(CodeErreur.UNAUTHENTICATED, "Authentification requise (jeton Bearer valide).");
    }
}
