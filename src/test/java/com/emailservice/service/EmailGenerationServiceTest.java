package com.emailservice.service;

import com.emailservice.config.LlmClientConfig;
import com.emailservice.dto.EmailGenerationRequest;
import com.emailservice.dto.EmailGenerationResponse;
import com.emailservice.model.JwtClaims;
import com.emailservice.repository.EmailLogRepository;
import com.emailservice.util.LlmResponseParser;
import com.emailservice.util.PromptBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailGenerationServiceTest {

    @Mock GroqLlmService     groqLlmService;
    @Mock PineconeRagService pineconeRagService;
    @Mock PromptBuilder      promptBuilder;
    @Mock LlmResponseParser  responseParser;
    @Mock EmailLogRepository emailLogRepository;
    @Mock LlmClientConfig    llmClientConfig;

    @InjectMocks EmailGenerationService service;

    // AuthService-style claims: subject = email/phone, userId = Long, no dept
    private JwtClaims userClaims;
    private JwtClaims instructorClaims;
    private JwtClaims adminClaims;
    private JwtClaims empClaims;

    @BeforeEach
    void setUp() {
        userClaims = JwtClaims.builder()
                .subject("student@school.com")
                .userId(10L)
                .roles(List.of("ROLE_USER"))
                .build();

        instructorClaims = JwtClaims.builder()
                .subject("prof@school.com")
                .userId(20L)
                .roles(List.of("ROLE_INSTRUCTOR"))
                .build();

        adminClaims = JwtClaims.builder()
                .subject("admin@school.com")
                .userId(1L)
                .roles(List.of("ROLE_ADMIN"))
                .build();

        empClaims = JwtClaims.builder()
                .subject("+919876543210")   // phone login
                .userId(30L)
                .roles(List.of("ROLE_EMP"))
                .build();
    }

    @Test
    void generate_withRagContext_ragFallbackFalse() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Follow up on course enrollment");

        when(pineconeRagService.retrieveContext(any(), any(), any()))
                .thenReturn("Some RAG context from Pinecone");
        when(promptBuilder.buildSystemPrompt()).thenReturn("system");
        when(promptBuilder.buildUserPrompt(any(), any())).thenReturn("user");
        when(groqLlmService.complete(any(), any())).thenReturn("{}");
        when(llmClientConfig.getGroqModel()).thenReturn("llama3-70b-8192");

        EmailGenerationResponse mockResp = EmailGenerationResponse.builder()
                .subject("Course Enrollment Follow-Up")
                .body("Dear Student...")
                .ragFallback(false).build();
        when(responseParser.parse(any(), eq(false), any(), anyLong()))
                .thenReturn(mockResp);

        EmailGenerationResponse result = service.generate(req, userClaims);

        assertThat(result.isRagFallback()).isFalse();
        verify(pineconeRagService).retrieveContext(any(), eq(userClaims), any());
    }

    @Test
    void generate_pineconeDown_ragFallbackTrue() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Cold outreach");

        when(pineconeRagService.retrieveContext(any(), any(), any())).thenReturn("");
        when(promptBuilder.buildSystemPrompt()).thenReturn("system");
        when(promptBuilder.buildUserPrompt(any(), any())).thenReturn("user");
        when(groqLlmService.complete(any(), any())).thenReturn("{}");
        when(llmClientConfig.getGroqModel()).thenReturn("llama3-70b-8192");

        EmailGenerationResponse mockResp = EmailGenerationResponse.builder()
                .ragFallback(true).build();
        when(responseParser.parse(any(), eq(true), any(), anyLong()))
                .thenReturn(mockResp);

        EmailGenerationResponse result = service.generate(req, userClaims);
        assertThat(result.isRagFallback()).isTrue();
    }

    @Test
    void generate_empWithPhoneSubject_logsCorrectly() {
        // ROLE_EMP using phone number as subject
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Internal announcement");

        when(pineconeRagService.retrieveContext(any(), any(), any())).thenReturn("");
        when(promptBuilder.buildSystemPrompt()).thenReturn("sys");
        when(promptBuilder.buildUserPrompt(any(), any())).thenReturn("usr");
        when(groqLlmService.complete(any(), any())).thenReturn("{}");
        when(llmClientConfig.getGroqModel()).thenReturn("model");
        when(responseParser.parse(any(), anyBoolean(), any(), anyLong()))
                .thenReturn(new EmailGenerationResponse());

        // Should not throw — phone as subject is valid
        service.generate(req, empClaims);
        verify(pineconeRagService).retrieveContext(any(), eq(empClaims), any());
    }

    @Test
    void generate_instructorClaims_canBulkGenerate() {
        assertThat(instructorClaims.canBulkGenerate()).isTrue();
        assertThat(instructorClaims.isFullAccess()).isFalse();
    }

    @Test
    void generate_adminClaims_fullAccessAndBulk() {
        assertThat(adminClaims.isFullAccess()).isTrue();
        assertThat(adminClaims.canBulkGenerate()).isTrue();
    }

    @Test
    void generate_persistsAuditLogWithUserIdAndSubject() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Test audit");

        when(pineconeRagService.retrieveContext(any(), any(), any())).thenReturn("");
        when(promptBuilder.buildSystemPrompt()).thenReturn("sys");
        when(promptBuilder.buildUserPrompt(any(), any())).thenReturn("usr");
        when(groqLlmService.complete(any(), any())).thenReturn("{}");
        when(llmClientConfig.getGroqModel()).thenReturn("model");
        when(responseParser.parse(any(), anyBoolean(), any(), anyLong()))
                .thenReturn(EmailGenerationResponse.builder()
                        .subject("S").body("B").build());

        service.generate(req, adminClaims);

        // Audit log should be saved — verify repository was called
        verify(emailLogRepository).save(argThat(log ->
                "admin@school.com".equals(log.getUserSubject()) &&
                Long.valueOf(1L).equals(log.getUserId())
        ));
    }
}
