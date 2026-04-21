package com.emailservice.model;

/**
 * Mirrors the RoleName enum from AuthService exactly.
 *
 * AuthService enum:
 *   ROLE_USER, ROLE_ADMIN, ROLE_INSTRUCTOR, ROLE_ORG, ROLE_EMP
 *
 * Token payload: "roles": ["ROLE_ADMIN"]  (String array, not objects)
 * Subject claim: email or phone number
 * Extra claim:   "id" (Long userId)
 *
 * Access tiers used by this service:
 *   Tier 1 – restricted (own dept):    ROLE_USER, ROLE_EMP
 *   Tier 2 – dept-level + bulk:        ROLE_INSTRUCTOR
 *   Tier 3 – full access + bulk:       ROLE_ADMIN, ROLE_ORG
 */
public final class Roles {

    // ── Raw role strings matching AuthService RoleName.name() ──────────────
    public static final String USER       = "ROLE_USER";
    public static final String ADMIN      = "ROLE_ADMIN";
    public static final String INSTRUCTOR = "ROLE_INSTRUCTOR";
    public static final String ORG        = "ROLE_ORG";
    public static final String EMP        = "ROLE_EMP";

    // ── Spring Security @PreAuthorize expressions (strip "ROLE_" prefix) ───
    public static final String HAS_USER       = "hasRole('USER')";
    public static final String HAS_ADMIN      = "hasRole('ADMIN')";
    public static final String HAS_INSTRUCTOR = "hasRole('INSTRUCTOR')";
    public static final String HAS_ORG        = "hasRole('ORG')";
    public static final String HAS_EMP        = "hasRole('EMP')";

    /** Bulk generation allowed for INSTRUCTOR, ADMIN, ORG */
    public static final String HAS_BULK_ACCESS =
            "hasAnyRole('INSTRUCTOR','ADMIN','ORG')";

    /** Full unrestricted access: ADMIN or ORG */
    public static final String HAS_FULL_ACCESS =
            "hasAnyRole('ADMIN','ORG')";

    private Roles() {}
}
