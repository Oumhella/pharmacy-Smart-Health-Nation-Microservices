package com.g4.msaigrc.security;

import com.g4.msaigrc.web.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class OwnershipGuard {
    private static final String NOT_FOUND_CODE = "AI_SYSTEM_NOT_FOUND";

    /** Restrict researcher operations to the owner; deliberately conceal another owner's resource. */
    public void requireOwner(String ownerUid) {
        String actorUid = currentUid();
        if (actorUid == null || !actorUid.equals(ownerUid)) {
            throw new ApiException.NotFound(NOT_FOUND_CODE, "Cette déclaration est introuvable.");
        }
    }

    /** Agents may access any declaration; researchers may access only their own. */
    public void requireOwnerOrAgencyAgent(String ownerUid) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_AGENT_AGENCE"))) {
            return;
        }
        requireOwner(ownerUid);
    }

    public String currentUid() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
            return jwtAuthentication.getToken().getClaimAsString("uid");
        }
        return null;
    }
}
