package com.emailservice.util;

import com.emailservice.model.JwtClaims;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Validates JWTs issued by the AuthService (JwtTokenUtil) and extracts claims.
 *
 * Must mirror AuthService exactly:
 *   - Algorithm : HS256
 *   - Secret    : ${jwt.secretKey}  (same property name / value as AuthService)
 *   - sub       : email or phone
 *   - "id"      : Long userId
 *   - "roles"   : String[]  e.g. ["ROLE_ADMIN"]
 *   - No "department" claim in token
 */
@Component
public class JwtUtil {

    private static final Logger logger = LoggerFactory.getLogger(JwtUtil.class);

    @Value("${jwt.secretKey}")
    private String secretKeyString;

    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        try {
            this.secretKey = Keys.hmacShaKeyFor(
                    secretKeyString.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            logger.error("Failed to init JWT secret key: {}", e.getMessage(), e);
            // Mirror AuthService fallback so behaviour is identical
            this.secretKey = Keys.hmacShaKeyFor(
                    "defaultSecretKey".getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Parse and validate a token, returning structured {@link JwtClaims}.
     *
     * @throws JwtException if token is invalid, expired, or tampered
     */
    public JwtClaims parseToken(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(secretKey)
                .build()
                .parseClaimsJws(token)
                .getBody();

        // sub → email or phone
        String subject = claims.getSubject();

        // "id" → Long (AuthService stores it as Long)
        Long userId = null;
        Object idObj = claims.get("id");
        if (idObj instanceof Number) {
            userId = ((Number) idObj).longValue();
        }

        // "roles" → String[]  stored as JSON array, arrives as List<String>
        List<String> roles = new ArrayList<>();
        Object rolesObj = claims.get("roles");
        if (rolesObj instanceof List<?> list) {
            for (Object r : list) {
                if (r != null) roles.add(r.toString());
            }
        } else if (rolesObj instanceof String[] arr) {
            roles = Arrays.asList(arr);
        } else if (rolesObj instanceof String s && !s.isBlank()) {
            roles = List.of(s);
        }

        return JwtClaims.builder()
                .subject(subject)
                .userId(userId)
                .roles(roles)
                .build();
    }

    /**
     * Returns {@code null} on any parse failure instead of throwing.
     * Used in {@link com.emailservice.filter.JwtAuthFilter}.
     */
    public JwtClaims tryParseToken(String token) {
        try {
            return parseToken(token);
        } catch (ExpiredJwtException e) {
            logger.debug("JWT expired: {}", e.getMessage());
        } catch (JwtException | IllegalArgumentException e) {
            logger.debug("JWT invalid: {}", e.getMessage());
        }
        return null;
    }

    /**
     * Extracts only the subject (email/phone) without full claim parsing.
     * Useful for quick identity checks.
     */
    public String extractSubject(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(secretKey)
                .build()
                .parseClaimsJws(token)
                .getBody()
                .getSubject();
    }
}
