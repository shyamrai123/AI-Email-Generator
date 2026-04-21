package com.emailservice.service;

import com.emailservice.config.LlmClientConfig;
import com.emailservice.dto.BulkEmailGenerationRequest;
import com.emailservice.dto.BulkEmailGenerationResponse;
import com.emailservice.dto.EmailGenerationRequest;
import com.emailservice.dto.EmailGenerationResponse;
import com.emailservice.model.EmailLog;
import com.emailservice.model.JwtClaims;
import com.emailservice.repository.EmailLogRepository;
import com.emailservice.util.LlmResponseParser;
import com.emailservice.util.PromptBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates the full email generation pipeline:
 *   1. Retrieve RAG context from Pinecone (role-scoped namespaces)
 *   2. Build prompt with injected context
 *   3. Submit to Groq LLM
 *   4. Parse JSON response
 *   5. Persist audit log
 *
 * NOTE: AuthService JWT has no "department" claim.
 * Department context (if needed) must come from the request body.
 *
 * Role access tiers from AuthService RoleName:
 *   ROLE_USER / ROLE_EMP    → restricted (emails + templates namespaces)
 *   ROLE_INSTRUCTOR         → dept-level (+ clients, products)
 *   ROLE_ADMIN / ROLE_ORG   → full access (all 6 namespaces)
 */
@Service
public class EmailGenerationService {

    private static final Logger logger =
            LoggerFactory.getLogger(EmailGenerationService.class);

    private final GroqLlmService     groqLlmService;
    private final PineconeRagService pineconeRagService;
    private final PromptBuilder      promptBuilder;
    private final LlmResponseParser  responseParser;
    private final EmailLogRepository emailLogRepository;
    private final LlmClientConfig    llmClientConfig;

    public EmailGenerationService(GroqLlmService groqLlmService,
                                  PineconeRagService pineconeRagService,
                                  PromptBuilder promptBuilder,
                                  LlmResponseParser responseParser,
                                  EmailLogRepository emailLogRepository,
                                  LlmClientConfig llmClientConfig) {
        this.groqLlmService     = groqLlmService;
        this.pineconeRagService = pineconeRagService;
        this.promptBuilder      = promptBuilder;
        this.responseParser     = responseParser;
        this.emailLogRepository = emailLogRepository;
        this.llmClientConfig    = llmClientConfig;
    }

    // ── Single generation ─────────────────────────────────────────────────

    public EmailGenerationResponse generate(EmailGenerationRequest request,
                                            JwtClaims claims) {
        long start = System.currentTimeMillis();

        // 1. RAG retrieval — empty string if Pinecone unavailable (ragFallback)
        String ragContext = pineconeRagService.retrieveContext(
                request.getPurpose(), claims, request.getNamespaces());
        boolean ragFallback = ragContext.isBlank();

        if (ragFallback) {
            logger.info("RAG context empty for subject={} — direct generation",
                    claims.getSubject());
        }

        // 2. Build prompt
        String systemPrompt = promptBuilder.buildSystemPrompt();
        String userPrompt   = promptBuilder.buildUserPrompt(request, ragContext);

        // 3. Groq LLM call
        String rawResponse = groqLlmService.complete(systemPrompt, userPrompt);
        long latencyMs     = System.currentTimeMillis() - start;

        // 4. Parse
        EmailGenerationResponse response = responseParser.parse(
                rawResponse, ragFallback, llmClientConfig.getGroqModel(), latencyMs);

        // 5. Audit
        persistLog(request, response, claims);

        logger.info("Email generated: subject={} userId={} latency={}ms ragFallback={}",
                claims.getSubject(), claims.getUserId(), latencyMs, ragFallback);

        return response;
    }

    // ── Bulk generation ───────────────────────────────────────────────────

    public BulkEmailGenerationResponse generateBulk(BulkEmailGenerationRequest bulk,
                                                     JwtClaims claims) {
        long start    = System.currentTimeMillis();
        int succeeded = 0, failed = 0;
        List<EmailGenerationResponse> results = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < bulk.getRequests().size(); i++) {
            try {
                results.add(generate(bulk.getRequests().get(i), claims));
                succeeded++;
            } catch (Exception e) {
                failed++;
                errors.add("Request[" + i + "]: " + e.getMessage());
                results.add(null);
                logger.warn("Bulk item {} failed: {}", i, e.getMessage());
                if (bulk.isFailFast()) break;
            }
        }

        return BulkEmailGenerationResponse.builder()
                .total(bulk.getRequests().size())
                .succeeded(succeeded)
                .failed(failed)
                .results(results)
                .errors(errors)
                .totalLatencyMs(System.currentTimeMillis() - start)
                .build();
    }

    // ── private ───────────────────────────────────────────────────────────

    private void persistLog(EmailGenerationRequest request,
                            EmailGenerationResponse response,
                            JwtClaims claims) {
        try {
            EmailLog emailLog = EmailLog.builder()
                    .userSubject(claims.getSubject())   // email or phone from JWT sub
                    .userId(claims.getUserId())          // numeric id from JWT "id" claim
                    .purpose(request.getPurpose())
                    .subject(response.getSubject())
                    .body(response.getBody())
                    .toneUsed(response.getToneUsed())
                    .wordCount(response.getWordCount())
                    .spamScore(response.getSpamScore())
                    .model(response.getModel())
                    .ragFallback(response.isRagFallback())
                    .latencyMs(response.getLatencyMs())
                    .build();
            emailLogRepository.save(emailLog);
        } catch (Exception e) {
            // Non-fatal — never block the API response
            logger.warn("Failed to persist email log for subject={}: {}",
                    claims.getSubject(), e.getMessage());
        }
    }
}
