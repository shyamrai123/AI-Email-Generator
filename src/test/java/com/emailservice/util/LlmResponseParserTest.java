package com.emailservice.util;

import com.emailservice.dto.EmailGenerationResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LlmResponseParserTest {

    private LlmResponseParser parser;

    @BeforeEach
    void setUp() {
        parser = new LlmResponseParser(new ObjectMapper());
    }

    @Test
    void parse_cleanJson_extractsAllFields() {
        String raw = """
                {
                  "subject": "Q3 Follow-Up",
                  "body": "Dear Client, I wanted to follow up on our Q3 proposal.",
                  "tone_used": "professional",
                  "word_count": 14,
                  "spam_score": 0.02
                }
                """;

        EmailGenerationResponse result = parser.parse(raw, false, "llama3-70b-8192", 500L);

        assertThat(result.getSubject()).isEqualTo("Q3 Follow-Up");
        assertThat(result.getToneUsed()).isEqualTo("professional");
        assertThat(result.getWordCount()).isEqualTo(14);
        assertThat(result.getSpamScore()).isEqualTo(0.02);
        assertThat(result.isRagFallback()).isFalse();
        assertThat(result.getLatencyMs()).isEqualTo(500L);
    }

    @Test
    void parse_stripsJsonCodeFence() {
        String raw = """
                ```json
                {"subject":"Hello","body":"World","tone_used":"casual","word_count":1,"spam_score":0.0}
                ```
                """;

        EmailGenerationResponse result = parser.parse(raw, true, "llama3-70b-8192", 300L);

        assertThat(result.getSubject()).isEqualTo("Hello");
        assertThat(result.isRagFallback()).isTrue();
    }

    @Test
    void parse_stripsPlainCodeFence() {
        String raw = "```\n{\"subject\":\"Hi\",\"body\":\"Test\",\"tone_used\":\"formal\",\"word_count\":1,\"spam_score\":0.1}\n```";

        EmailGenerationResponse result = parser.parse(raw, false, "llama3-70b-8192", 200L);

        assertThat(result.getSubject()).isEqualTo("Hi");
    }

    @Test
    void parse_fallsBackGracefully_onMalformedJson() {
        String raw = "This is not JSON at all.";

        EmailGenerationResponse result = parser.parse(raw, false, "llama3-70b-8192", 100L);

        // Should return degraded response rather than throwing
        assertThat(result).isNotNull();
        assertThat(result.getBody()).contains("not JSON");
    }
}
