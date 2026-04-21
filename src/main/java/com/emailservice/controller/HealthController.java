package com.emailservice.controller;

import com.emailservice.config.LlmClientConfig;
import com.emailservice.service.GroqLlmService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Public health and status endpoints.
 * All endpoints are permit-all (see SecurityConfig).
 *
 * GET /api/v1/health         – basic liveness probe
 * GET /api/v1/health/llm     – Groq LLM connectivity check
 * GET /api/v1/health/status  – full component status summary
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/health")
@RequiredArgsConstructor
public class HealthController {

    private final GroqLlmService groqLlmService;
    private final LlmClientConfig llmClientConfig;

    @Value("${spring.application.name}")
    private String appName;

    // ─── Liveness probe ──────────────────────────────────────────────────────

    @GetMapping
    public ResponseEntity<Map<String, Object>> liveness() {
        return ResponseEntity.ok(Map.of(
                "status",    "UP",
                "service",   appName,
                "timestamp", Instant.now().toString()
        ));
    }

    // ─── Groq LLM connectivity ───────────────────────────────────────────────

    @GetMapping("/llm")
    public ResponseEntity<Map<String, Object>> llmHealth() {
        long start  = System.currentTimeMillis();
        boolean ok  = groqLlmService.isHealthy();
        long latency = System.currentTimeMillis() - start;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("provider",  "Groq");
        body.put("model",     llmClientConfig.getGroqModel());
        body.put("baseUrl",   llmClientConfig.getGroqBaseUrl());
        body.put("status",    ok ? "UP" : "DOWN");
        body.put("latencyMs", latency);
        body.put("timestamp", Instant.now().toString());

        return ok ? ResponseEntity.ok(body) : ResponseEntity.status(503).body(body);
    }

    // ─── Full status summary ─────────────────────────────────────────────────

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> fullStatus() {
        boolean groqOk = groqLlmService.isHealthy();

        Map<String, Object> llm = Map.of(
                "provider", "Groq",
                "model",    llmClientConfig.getGroqModel(),
                "status",   groqOk ? "UP" : "DOWN"
        );

        Map<String, Object> embeddings = Map.of(
                "provider", "HuggingFace",
                "model",    llmClientConfig.getHfModel(),
                "status",   "CONFIGURED"   // HF is checked lazily at runtime
        );

        Map<String, Object> vectorStore = Map.of(
                "provider",   "Pinecone",
                "indexHost",  llmClientConfig.getPineconeIndexHost(),
                "status",     "CONFIGURED"  // Pinecone is checked lazily at runtime
        );

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("service",    appName);
        body.put("overall",    groqOk ? "UP" : "DEGRADED");
        body.put("llm",        llm);
        body.put("embeddings", embeddings);
        body.put("vectorStore", vectorStore);
        body.put("timestamp",  Instant.now().toString());

        return ResponseEntity.ok(body);
    }
}
