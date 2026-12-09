package com.g1.msidentiteins.service.compte;

import com.g1.msidentiteins.entity.Role;
import com.g1.msidentiteins.security.ActorContext;
import com.g1.msidentiteins.security.MethodSecurityConfig;
import com.g1.msidentiteins.security.PlatformRoles;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Who is performing the current request, for the {@code created_by} / {@code updated_by} audit fields. */
@Component
public class CurrentActor {

    static final String SYSTEM = "system";
    private static final String MANAGEMENT_SCOPE_AUTHORITY = "SCOPE_" + MethodSecurityConfig.ACCOUNT_MANAGEMENT_SCOPE;
    private static final String SUPER_ADMIN_AUTHORITY = PlatformRoles.AUTHORITY_PREFIX + Role.SUPER_ADMIN.name();

    public String id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return SYSTEM;
        }
        if (authentication.getPrincipal() instanceof ActorContext actor && actor.actorId() != null) {
            return actor.actorId();
        }
        String name = authentication.getName();
        return name != null && !name.isBlank() ? name : SYSTEM;
    }

    /**
     * True if the caller is limited to creating brand-new PHARMACIEN accounts: it holds the
     * pharmacist-creation scope (G2 Sentinel) but cannot manage every account.
     */
    public boolean isLimitedToNewPharmacists() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || canManageAllAccounts()) {
            return false;
        }
        String scope = "SCOPE_" + MethodSecurityConfig.PHARMACIST_CREATION_SCOPE;
        return authentication.getAuthorities().stream().anyMatch(a -> scope.equals(a.getAuthority()));
    }

    /**
     * True if the caller may manage every account (same rule as {@code MethodSecurityConfig.CAN_MANAGE_ACCOUNTS}):
     * a client with the account-management scope or a SUPER_ADMIN user. False for a receptionist.
     */
    public boolean canManageAllAccounts() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority -> MANAGEMENT_SCOPE_AUTHORITY.equals(authority) || SUPER_ADMIN_AUTHORITY.equals(authority));
    }
}
