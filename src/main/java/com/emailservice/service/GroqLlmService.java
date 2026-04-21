package com.emailservice.service;

import com.emailservice.config.LlmClientConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * OpenAI-compatible Groq API client.
 * Handles prompt submission, response parsing, and retry logic.
 */
@Slf4j
@Service
public class GroqLlmService {

    private final LlmClientConfig config;
    private final ObjectMapper objectMapper;
    private final RestTemplate groqRestTemplate;

    public GroqLlmService(LlmClientConfig config,
                          ObjectMapper objectMapper,
                          @Qualifier("groqRestTemplate") RestTemplate groqRestTemplate) {
        this.config = config;
        this.objectMapper = objectMapper;
        this.groqRestTemplate = groqRestTemplate;
    }

    /**
     * Submit a chat-completion prompt to Groq and return the raw assistant text.
     *
     * @param systemPrompt the system instructions
     * @param userPrompt   the user message (containing RAG context + task)
     * @return raw text content from the model
     */
    public String complete(String systemPrompt, String userPrompt) {
        String url = config.getGroqBaseUrl() + "/chat/completions";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(config.getGroqApiKey());

        Map<String, Object> body = Map.of(
                "model", config.getGroqModel(),
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user",   "content", userPrompt)
                ),
                "temperature", 0.7,
                "max_tokens",  2048
        );

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        int attempt = 0;
        Exception lastException = null;

        while (attempt <= config.getMaxRetries()) {
            try {
                ResponseEntity<String> response =
                        groqRestTemplate.exchange(url, HttpMethod.POST, entity, String.class);
                return extractContent(response.getBody());
            } catch (RestClientException e) {
                lastException = e;
                attempt++;
                log.warn("Groq attempt {}/{} failed: {}", attempt,
                        config.getMaxRetries() + 1, e.getMessage());
                if (attempt <= config.getMaxRetries()) {
                    sleep(1000L * attempt);
                }
            }
        }

        throw new RuntimeException(
                "Groq LLM unavailable after " + (config.getMaxRetries() + 1) + " attempts",
                lastException);
    }

    /**
     * Quick connectivity probe. Returns false instead of throwing.
     */
    public boolean isHealthy() {
        try {
            complete("You are a health-check assistant. Reply with one word.", "Reply with: OK");
            return true;
        } catch (Exception e) {
            log.warn("Groq health check failed: {}", e.getMessage());
            return false;
        }
    }

    // -------------------------------------------------------------------------

    private String extractContent(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            return root.path("choices")
                       .get(0)
                       .path("message")
                       .path("content")
                       .asText();
        } catch (Exception e) {
            log.error("Failed to parse Groq response: {}", responseBody);
            throw new RuntimeException("Groq response parsing failed", e);
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
