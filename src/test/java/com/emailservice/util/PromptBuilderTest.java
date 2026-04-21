package com.emailservice.util;

import com.emailservice.dto.EmailGenerationRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PromptBuilderTest {

    private PromptBuilder promptBuilder;

    @BeforeEach
    void setUp() {
        promptBuilder = new PromptBuilder();
    }

    @Test
    void buildSystemPrompt_containsJsonStructure() {
        String system = promptBuilder.buildSystemPrompt();
        assertThat(system).contains("subject");
        assertThat(system).contains("body");
        assertThat(system).contains("tone_used");
        assertThat(system).contains("word_count");
        assertThat(system).contains("spam_score");
        assertThat(system).contains("JSON");
    }

    @Test
    void buildUserPrompt_withRagContext_injectsContextBlock() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Follow up on course enrollment");

        String prompt = promptBuilder.buildUserPrompt(req, "RAG context here");

        assertThat(prompt).contains("RAG context here");
        assertThat(prompt).contains("Relevant Context");
        assertThat(prompt).contains("Follow up on course enrollment");
    }

    @Test
    void buildUserPrompt_noRagContext_omitsContextBlock() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Cold outreach email");

        String prompt = promptBuilder.buildUserPrompt(req, "");

        assertThat(prompt).doesNotContain("Relevant Context");
        assertThat(prompt).contains("Cold outreach email");
    }

    @Test
    void buildUserPrompt_withAllFields_includesAll() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Quarterly update");
        req.setRecipientContext("John, Head of Engineering");
        req.setTone("formal");
        req.setDepartment("engineering");
        req.setTargetWordCount(150);
        req.setAdditionalInstructions("Include metrics");
        req.setContextVariables(Map.of("company", "Acme Corp", "quarter", "Q3"));

        String prompt = promptBuilder.buildUserPrompt(req, "");

        assertThat(prompt).contains("John, Head of Engineering");
        assertThat(prompt).contains("formal");
        assertThat(prompt).contains("engineering");
        assertThat(prompt).contains("150");
        assertThat(prompt).contains("Include metrics");
        assertThat(prompt).contains("Acme Corp");
        assertThat(prompt).contains("Q3");
    }

    @Test
    void buildUserPrompt_nullOptionalFields_noNullStrings() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Minimal request");

        String prompt = promptBuilder.buildUserPrompt(req, null);

        assertThat(prompt).doesNotContain("null");
        assertThat(prompt).doesNotContain("Recipient:");
        assertThat(prompt).doesNotContain("Desired tone:");
        assertThat(prompt).contains("Minimal request");
    }

    @Test
    void buildUserPrompt_endsWithJsonInstruction() {
        EmailGenerationRequest req = new EmailGenerationRequest();
        req.setPurpose("Test");

        String prompt = promptBuilder.buildUserPrompt(req, "");

        assertThat(prompt.trim()).endsWith("Respond with the JSON object only.");
    }
}
