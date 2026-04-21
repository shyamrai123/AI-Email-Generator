package com.emailservice.integration;

import com.emailservice.dto.EmailGenerationRequest;
import com.emailservice.model.JwtClaims;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.emailservice.service.EmailGenerationService;
import com.emailservice.dto.EmailGenerationResponse;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full Spring Security filter chain integration tests.
 *
 * Builds JWTs exactly like AuthService (JwtTokenUtil.generateToken):
 *   - HS256, shared secret
 *   - sub = email or phone
 *   - "roles" = String[]
 *   - "id" = Long
 *
 * Verifies that the complete filter → security → controller pipeline
 * accepts valid tokens and rejects invalid/expired/wrong-role ones.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        // Use same property name as AuthService
        "jwt.secretKey=integration-test-secret-key-at-least-32-chars!!",
        "groq.api.key=test-groq-key",
        "huggingface.api.key=test-hf-key",
        "pinecone.api.key=test-pinecone-key",
        "pinecone.index.host=http://localhost:9999",
        "spring.datasource.url=jdbc:h2:mem:integrationdb;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class EmailGenerationIntegrationTest {

    private static final String SECRET =
            "integration-test-secret-key-at-least-32-chars!!";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    // Mock the service so tests don't hit real Groq/Pinecone
    @MockBean EmailGenerationService emailGenerationService;

    // ── Token builder — mirrors AuthService JwtTokenUtil.generateToken ───

    private String buildToken(String subject, Long userId, String... roles) {
        return Jwts.builder()
                .setSubject(subject)
                .claim("roles", roles)
                .claim("id", userId)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();
    }

    private String expiredToken(String subject, String... roles) {
        return Jwts.builder()
                .setSubject(subject)
                .claim("roles", roles)
                .claim("id", 1L)
                .setExpiration(new Date(System.currentTimeMillis() - 10_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();
    }

    // ── /generate tests ──────────────────────────────────────────────────

    @Test
    void generate_validUserToken_200() throws Exception {
        when(emailGenerationService.generate(any(), any()))
                .thenReturn(EmailGenerationResponse.builder()
                        .subject("Test Subject").body("Test body.")
                        .toneUsed("professional").wordCount(2)
                        .spamScore(0.01).ragFallback(false)
                        .model("llama3-70b-8192").latencyMs(500L)
                        .build());

        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Follow up with student");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .header("Authorization",
                                "Bearer " + buildToken("student@school.com", 10L, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Test Subject"))
                .andExpect(jsonPath("$.ragFallback").value(false));
    }

    @Test
    void generate_validEmpTokenWithPhone_200() throws Exception {
        when(emailGenerationService.generate(any(), any()))
                .thenReturn(EmailGenerationResponse.builder()
                        .subject("Staff Update").body("Body.").build());

        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Internal announcement");

        // ROLE_EMP uses phone as subject — valid login method in AuthService
        mockMvc.perform(post("/api/v1/emails/generate")
                        .header("Authorization",
                                "Bearer " + buildToken("+919876543210", 30L, "ROLE_EMP"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    void generate_noAuthHeader_401() throws Exception {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Test");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void generate_expiredToken_401() throws Exception {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Test");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .header("Authorization",
                                "Bearer " + expiredToken("user@test.com", "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void generate_wrongSecret_401() throws Exception {
        String wrongToken = Jwts.builder()
                .setSubject("attacker@evil.com")
                .claim("roles", new String[]{"ROLE_ADMIN"})
                .claim("id", 999L)
                .setExpiration(new Date(System.currentTimeMillis() + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(
                        "totally-wrong-secret-key-for-testing!!XY"
                                .getBytes(StandardCharsets.UTF_8)),
                        SignatureAlgorithm.HS256)
                .compact();

        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Test");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .header("Authorization", "Bearer " + wrongToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void generate_missingPurpose_400() throws Exception {
        // Valid token but empty request body
        mockMvc.perform(post("/api/v1/emails/generate")
                        .header("Authorization",
                                "Bearer " + buildToken("user@test.com", 1L, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.purpose").exists());
    }

    // ── /bulk role tests ─────────────────────────────────────────────────

    @Test
    void bulk_instructorToken_200() throws Exception {
        when(emailGenerationService.generateBulk(any(), any()))
                .thenReturn(com.emailservice.dto.BulkEmailGenerationResponse.builder()
                        .total(1).succeeded(1).failed(0).build());

        String body = "{\"requests\":[{\"purpose\":\"test\"}],\"failFast\":false}";

        mockMvc.perform(post("/api/v1/emails/bulk")
                        .header("Authorization",
                                "Bearer " + buildToken("prof@school.com", 20L, "ROLE_INSTRUCTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void bulk_userToken_403() throws Exception {
        String body = "{\"requests\":[{\"purpose\":\"test\"}]}";

        mockMvc.perform(post("/api/v1/emails/bulk")
                        .header("Authorization",
                                "Bearer " + buildToken("user@test.com", 5L, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void bulk_empToken_403() throws Exception {
        String body = "{\"requests\":[{\"purpose\":\"test\"}]}";

        mockMvc.perform(post("/api/v1/emails/bulk")
                        .header("Authorization",
                                "Bearer " + buildToken("+911234567890", 31L, "ROLE_EMP"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    // ── /health (public) ─────────────────────────────────────────────────

    @Test
    void health_noToken_200() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    // ── /ingestion role guard ─────────────────────────────────────────────

    @Test
    void ingest_instructorToken_403() throws Exception {
        String body = "{\"documentId\":\"d\",\"text\":\"t\",\"namespace\":\"emails\"}";

        mockMvc.perform(post("/api/v1/ingestion/document")
                        .header("Authorization",
                                "Bearer " + buildToken("prof@school.com", 20L, "ROLE_INSTRUCTOR"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }
}
