package com.emailservice.util;

import com.emailservice.dto.EmailGenerationResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Parses the raw LLM text into a typed {@link EmailGenerationResponse}.
 *
 * Handles cases where the model wraps output in markdown/code fences.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LlmResponseParser {

    private final ObjectMapper objectMapper;

    public EmailGenerationResponse parse(String rawResponse, boolean ragFallback,
                                         String model, long latencyMs) {
        String cleaned = stripFences(rawResponse.trim());

        try {
            JsonNode root = objectMapper.readTree(cleaned);

            String subject   = root.path("subject").asText("(No subject)");
            String body      = root.path("body").asText("");
            String toneUsed  = root.path("tone_used").asText("professional");
            int wordCount    = root.path("word_count").asInt(countWords(body));
            double spamScore = root.path("spam_score").asDouble(0.0);

            return EmailGenerationResponse.builder()
                    .subject(subject)
                    .body(body)
                    .toneUsed(toneUsed)
                    .wordCount(wordCount)
                    .spamScore(spamScore)
                    .ragFallback(ragFallback)
                    .generatedBy("Groq")
                    .model(model)
                    .latencyMs(latencyMs)
                    .build();

        } catch (Exception e) {
            log.error("JSON parse error. Raw LLM output: {}", cleaned);
            // Return a graceful degraded response rather than throwing
            return EmailGenerationResponse.builder()
                    .subject("Generated Email")
                    .body(cleaned)
                    .toneUsed("unknown")
                    .wordCount(countWords(cleaned))
                    .spamScore(0.0)
                    .ragFallback(ragFallback)
                    .generatedBy("Groq")
                    .model(model)
                    .latencyMs(latencyMs)
                    .build();
        }
    }

    // ─── private helpers ────────────────────────────────────────────────────

    /**
     * Remove Markdown code fences that some models emit even when told not to.
     * Handles: ```json ... ``` and ``` ... ```
     */
    private String stripFences(String text) {
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence    = text.lastIndexOf("```");
            if (firstNewline != -1 && lastFence > firstNewline) {
                return text.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return text;
    }

    private int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }
}
