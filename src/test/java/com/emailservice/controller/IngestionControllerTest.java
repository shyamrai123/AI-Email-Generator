package com.emailservice.controller;

import com.emailservice.model.JwtClaims;
import com.emailservice.service.VectorIngestionService;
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
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(IngestionController.class)
class IngestionControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean VectorIngestionService ingestionService;

    private UsernamePasswordAuthenticationToken authFor(String subject,
                                                        Long userId,
                                                        String role) {
        JwtClaims claims = JwtClaims.builder()
                .subject(subject).userId(userId).roles(List.of(role)).build();
        return new UsernamePasswordAuthenticationToken(
                claims, null, List.of(new SimpleGrantedAuthority(role)));
    }

    // ── /document ────────────────────────────────────────────────────────

    @Test
    void ingestDocument_200_forRoleAdmin() throws Exception {
        var auth = authFor("admin@school.com", 1L, "ROLE_ADMIN");
        doNothing().when(ingestionService).ingest(any(), any(), any(), any(), any());

        String body = objectMapper.writeValueAsString(Map.of(
                "documentId", "doc-001",
                "text",       "Course syllabus content here.",
                "namespace",  "products"
        ));

        mockMvc.perform(post("/api/v1/ingestion/document")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.documentId").value("doc-001"));
    }

    @Test
    void ingestDocument_200_forRoleOrg() throws Exception {
        var auth = authFor("org@company.com", 99L, "ROLE_ORG");
        doNothing().when(ingestionService).ingest(any(), any(), any(), any(), any());

        String body = objectMapper.writeValueAsString(Map.of(
                "documentId", "policy-001",
                "text",       "Company policy document.",
                "namespace",  "policies"
        ));

        mockMvc.perform(post("/api/v1/ingestion/document")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    void ingestDocument_403_forRoleInstructor() throws Exception {
        var auth = authFor("prof@school.com", 20L, "ROLE_INSTRUCTOR");

        String body = objectMapper.writeValueAsString(Map.of(
                "documentId", "doc-002",
                "text",       "Some text.",
                "namespace",  "emails"
        ));

        mockMvc.perform(post("/api/v1/ingestion/document")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
    }

    @Test
    void ingestDocument_403_forRoleUser() throws Exception {
        var auth = authFor("student@school.com", 10L, "ROLE_USER");

        mockMvc.perform(post("/api/v1/ingestion/document")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"d\",\"text\":\"t\",\"namespace\":\"emails\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void ingestDocument_400_missingRequiredFields() throws Exception {
        var auth = authFor("admin@school.com", 1L, "ROLE_ADMIN");

        // Missing "text" field
        mockMvc.perform(post("/api/v1/ingestion/document")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentId\":\"doc-x\",\"namespace\":\"emails\"}"))
                .andExpect(status().isBadRequest());
    }

    // ── /batch ───────────────────────────────────────────────────────────

    @Test
    void ingestBatch_200_forRoleAdmin() throws Exception {
        var auth = authFor("admin@school.com", 1L, "ROLE_ADMIN");
        when(ingestionService.ingestBatch(any(), any()))
                .thenReturn(Map.of("doc-a", "SUCCESS", "doc-b", "SUCCESS"));

        String body = """
            {
              "items": [
                {"documentId":"doc-a","text":"Text A","namespace":"emails"},
                {"documentId":"doc-b","text":"Text B","namespace":"templates"}
              ]
            }
            """;

        mockMvc.perform(post("/api/v1/ingestion/batch")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.doc-a").value("SUCCESS"))
                .andExpect(jsonPath("$.doc-b").value("SUCCESS"));
    }

    @Test
    void ingestBatch_callsServiceWithCorrectClaims() throws Exception {
        var auth = authFor("admin@school.com", 1L, "ROLE_ADMIN");
        when(ingestionService.ingestBatch(any(), any())).thenReturn(Map.of());

        String body = "{\"items\":[{\"documentId\":\"d\",\"text\":\"t\",\"namespace\":\"emails\"}]}";

        mockMvc.perform(post("/api/v1/ingestion/batch")
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        verify(ingestionService).ingestBatch(any(),
                argThat(c -> "admin@school.com".equals(c.getSubject())
                          && Long.valueOf(1L).equals(c.getUserId())));
    }
}
