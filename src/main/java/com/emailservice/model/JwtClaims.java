package com.emailservice.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Parsed claims from the AuthService JWT.
 *
 * Token structure (from JwtTokenUtil.generateToken):
 *   sub   → email or phone (the "username" used at login)
 *   id    → userId (Long)
 *   roles → String[]  e.g. ["ROLE_ADMIN"]
 *
 * NOTE: AuthService does NOT include a "department" claim.
 * Department must be provided in the request body or resolved
 * from a user-profile lookup if needed.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JwtClaims {

    /** Value of the "sub" claim — email or phone number. */
    private String subject;

    /** Value of the "id" claim — AuthService user primary key. */
    private Long userId;

    /**
     * Values of the "roles" claim — mirrors AuthService RoleName.name().
     * Examples: ["ROLE_USER"], ["ROLE_ADMIN"], ["ROLE_INSTRUCTOR"]
     */
    private List<String> roles;

    // ── Convenience role checks ────────────────────────────────────────────

    public boolean hasRole(String role) {
        return roles != null && roles.contains(role);
    }

    /** ROLE_ADMIN */
    public boolean isAdmin() {
        return hasRole(Roles.ADMIN);
    }

    /** ROLE_ORG */
    public boolean isOrg() {
        return hasRole(Roles.ORG);
    }

    /** ROLE_INSTRUCTOR — treated as manager-level (dept access + bulk) */
    public boolean isInstructor() {
        return hasRole(Roles.INSTRUCTOR);
    }

    /** ROLE_USER */
    public boolean isUser() {
        return hasRole(Roles.USER);
    }

    /** ROLE_EMP — treated same as ROLE_USER (restricted to own context) */
    public boolean isEmp() {
        return hasRole(Roles.EMP);
    }

    /** True for ADMIN or ORG — full unrestricted access. */
    public boolean isFullAccess() {
        return isAdmin() || isOrg();
    }

    /** True for INSTRUCTOR, ADMIN, or ORG — may use bulk generation. */
    public boolean canBulkGenerate() {
        return isInstructor() || isAdmin() || isOrg();
    }

    /**
     * Returns a display-friendly identifier.
     * Prefer email/phone (sub), fall back to userId string.
     */
    public String getDisplayIdentifier() {
        return subject != null ? subject : (userId != null ? userId.toString() : "unknown");
    }
}
