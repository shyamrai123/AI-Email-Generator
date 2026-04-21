package com.emailservice.util;

import com.emailservice.model.JwtClaims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests JwtUtil against tokens built exactly like AuthService's JwtTokenUtil.generateToken:
 *   .setSubject(username)           ← email or phone
 *   .claim("roles", String[])       ← role names array
 *   .claim("id", Long)              ← userId
 */
class JwtUtilTest {

    // Must be ≥32 bytes for HS256
    private static final String SECRET =
            "test-secret-key-that-is-at-least-32-bytes!!";

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() throws Exception {
        jwtUtil = new JwtUtil();
        var field = JwtUtil.class.getDeclaredField("secretKeyString");
        field.setAccessible(true);
        field.set(jwtUtil, SECRET);
        jwtUtil.init();
    }

    // ── Helpers matching AuthService JwtTokenUtil.generateToken exactly ──

    private String buildAuthServiceToken(String subject, Long userId,
                                         String... roles) {
        return Jwts.builder()
                .setSubject(subject)
                .claim("roles", roles)          // String[] — same as AuthService
                .claim("id", userId)            // Long     — same as AuthService
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();
    }

    // ── Tests ─────────────────────────────────────────────────────────────

    @Test
    void parseToken_userRole_extractsAllClaims() {
        String token = buildAuthServiceToken("user@test.com", 42L, "ROLE_USER");

        JwtClaims claims = jwtUtil.parseToken(token);

        assertThat(claims.getSubject()).isEqualTo("user@test.com");
        assertThat(claims.getUserId()).isEqualTo(42L);
        assertThat(claims.getRoles()).containsExactly("ROLE_USER");
        assertThat(claims.isUser()).isTrue();
        assertThat(claims.isAdmin()).isFalse();
        assertThat(claims.canBulkGenerate()).isFalse();
    }

    @Test
    void parseToken_adminRole_fullAccessAndBulk() {
        String token = buildAuthServiceToken("admin@test.com", 1L, "ROLE_ADMIN");

        JwtClaims claims = jwtUtil.parseToken(token);

        assertThat(claims.isAdmin()).isTrue();
        assertThat(claims.isFullAccess()).isTrue();
        assertThat(claims.canBulkGenerate()).isTrue();
    }

    @Test
    void parseToken_instructorRole_bulkAllowedNotFullAccess() {
        String token = buildAuthServiceToken("prof@school.com", 7L, "ROLE_INSTRUCTOR");

        JwtClaims claims = jwtUtil.parseToken(token);

        assertThat(claims.isInstructor()).isTrue();
        assertThat(claims.canBulkGenerate()).isTrue();
        assertThat(claims.isFullAccess()).isFalse();  // not ADMIN or ORG
    }

    @Test
    void parseToken_orgRole_fullAccess() {
        String token = buildAuthServiceToken("org@company.com", 99L, "ROLE_ORG");

        JwtClaims claims = jwtUtil.parseToken(token);

        assertThat(claims.isOrg()).isTrue();
        assertThat(claims.isFullAccess()).isTrue();
        assertThat(claims.canBulkGenerate()).isTrue();
    }

    @Test
    void parseToken_empRole_restrictedLikeUser() {
        String token = buildAuthServiceToken("emp@company.com", 55L, "ROLE_EMP");

        JwtClaims claims = jwtUtil.parseToken(token);

        assertThat(claims.isEmp()).isTrue();
        assertThat(claims.isFullAccess()).isFalse();
        assertThat(claims.canBulkGenerate()).isFalse();
    }

    @Test
    void parseToken_phoneSubject_extractsCorrectly() {
        // AuthService allows phone as subject
        String token = buildAuthServiceToken("+919876543210", 88L, "ROLE_USER");

        JwtClaims claims = jwtUtil.parseToken(token);

        assertThat(claims.getSubject()).isEqualTo("+919876543210");
        assertThat(claims.getUserId()).isEqualTo(88L);
    }

    @Test
    void tryParseToken_expiredToken_returnsNull() {
        String expired = Jwts.builder()
                .setSubject("user@test.com")
                .claim("roles", new String[]{"ROLE_USER"})
                .claim("id", 1L)
                .setExpiration(new Date(System.currentTimeMillis() - 10_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();

        assertThat(jwtUtil.tryParseToken(expired)).isNull();
    }

    @Test
    void tryParseToken_wrongSecret_returnsNull() {
        String token = Jwts.builder()
                .setSubject("x@y.com")
                .claim("roles", new String[]{"ROLE_USER"})
                .claim("id", 1L)
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(
                        "completely-different-secret-key!!XYZ".getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();

        assertThat(jwtUtil.tryParseToken(token)).isNull();
    }

    @Test
    void tryParseToken_garbage_returnsNull() {
        assertThat(jwtUtil.tryParseToken("not.a.valid.jwt")).isNull();
    }
}
