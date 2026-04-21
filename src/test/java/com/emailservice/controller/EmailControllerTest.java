package com.emailservice.controller;

import com.emailservice.dto.EmailGenerationRequest;
import com.emailservice.dto.EmailGenerationResponse;
import com.emailservice.model.JwtClaims;
import com.emailservice.service.EmailGenerationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EmailController.class)
class EmailControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean EmailGenerationService emailGenerationService;
    @MockBean com.emailservice.repository.EmailLogRepository emailLogRepository;

    // ── Helpers ───────────────────────────────────────────────────────────

    private UsernamePasswordAuthenticationToken authFor(String subject,
                                                        Long userId,
                                                        String role) {
        JwtClaims claims = JwtClaims.builder()
                .subject(subject)
                .userId(userId)
                .roles(List.of(role))
                .build();
        return new UsernamePasswordAuthenticationToken(
                claims, null, List.of(new SimpleGrantedAuthority(role)));
    }

    // ── Tests ─────────────────────────────────────────────────────────────

    @Test
    void generate_200_forRoleUser() throws Exception {
        var auth = authFor("student@school.com", 10L, "ROLE_USER");

        EmailGenerationResponse mockResp = EmailGenerationResponse.builder()
                .subject("Enrollment Follow-Up")
                .body("Dear Student, ...")
                .toneUsed("professional")
                .wordCount(5)
                .spamScore(0.02)
                .ragFallback(false)
                .model("llama3-70b-8192")
                .latencyMs(900L)
                .build();

        when(emailGenerationService.generate(any(), any())).thenReturn(mockResp);

        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Follow up on course enrollment");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Enrollment Follow-Up"))
                .andExpect(jsonPath("$.toneUsed").value("professional"))
                .andExpect(jsonPath("$.ragFallback").value(false));
    }

    @Test
    void generate_200_forRoleEmpWithPhoneSubject() throws Exception {
        // ROLE_EMP uses phone number as JWT subject
        var auth = authFor("+919876543210", 30L, "ROLE_EMP");

        when(emailGenerationService.generate(any(), any()))
                .thenReturn(EmailGenerationResponse.builder()
                        .subject("Announcement").body("...").build());

        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Internal staff update");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    void generate_401_forUnauthenticated() throws Exception {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Some purpose");

        mockMvc.perform(post("/api/v1/emails/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void bulk_200_forRoleInstructor() throws Exception {
        var auth = authFor("prof@school.com", 20L, "ROLE_INSTRUCTOR");

        when(emailGenerationService.generateBulk(any(), any()))
                .thenReturn(com.emailservice.dto.BulkEmailGenerationResponse.builder()
                        .total(1).succeeded(1).failed(0).build());

        String body = "{\"requests\":[{\"purpose\":\"test\"}],\"failFast\":false}";

        mockMvc.perform(post("/api/v1/emails/bulk")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void bulk_403_forRoleUser() throws Exception {
        var auth = authFor("student@school.com", 10L, "ROLE_USER");

        mockMvc.perform(post("/api/v1/emails/bulk")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requests\":[{\"purpose\":\"test\"}]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void bulk_403_forRoleEmp() throws Exception {
        var auth = authFor("+911234567890", 31L, "ROLE_EMP");

        mockMvc.perform(post("/api/v1/emails/bulk")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requests\":[{\"purpose\":\"test\"}]}"))
                .andExpect(status().isForbidden());
    }
}
