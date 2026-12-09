package com.g4.mscertificationdmia.security;

import com.g4.mscertificationdmia.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.stream.Collectors;

/** Caller identity (uid + internal roles) and the object-level rule of spec 3.3 / 10.1. */
public record CurrentUser(String uid, Set<String> roles) {

    public static CurrentUser current() {
        return from(SecurityContextHolder.getContext().getAuthentication());
    }

    public static CurrentUser from(Authentication auth) {
        Set<String> roles = auth.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .collect(Collectors.toSet());
        return new CurrentUser(auth.getName(), roles);
    }

    public boolean isResearcher() { return roles.contains(Roles.CHERCHEUR); }
    public boolean isAgent()      { return roles.contains(Roles.AGENT_AGENCE); }
    public boolean isCommittee()  { return roles.contains(Roles.MEMBRE_COMITE); }

    /** Agents and committee members see every dossier. */
    public boolean isStaff() { return isAgent() || isCommittee(); }

    /**
     * Owner or staff may proceed. Anyone else gets 404, not 403,
     * so the existence of another researcher's dossier is not revealed (spec 10.1).
     */
    public void requireOwnerOrStaff(String ownerUid) {
        if (!isStaff() && !uid.equals(ownerUid)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
        }
    }

    /** Only the owner may proceed (submit, withdraw). Anyone else gets 404, like in requireOwnerOrStaff. */
    public void requireOwner(String ownerUid) {
        if (!uid.equals(ownerUid)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
        }
    }
}