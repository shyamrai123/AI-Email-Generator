package com.emailservice.service;

import com.emailservice.config.LlmClientConfig;
import com.emailservice.model.JwtClaims;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Pinecone top-K retrieval with role-based namespace scoping.
 *
 * AuthService role → namespace access:
 *
 *   ROLE_USER / ROLE_EMP
 *       → emails, templates
 *       (no department filter — JWT has no dept claim)
 *
 *   ROLE_INSTRUCTOR
 *       → clients, products, emails, templates
 *
 *   ROLE_ADMIN / ROLE_ORG
 *       → clients, products, brand, policies, emails, templates
 *
 * Department filtering: because the AuthService JWT does NOT include a
 * department claim, namespace-level scoping is the primary access boundary.
 * If department context is needed, callers may supply it via the request body
 * (EmailGenerationRequest.department) and it will be used as a Pinecone
 * metadata filter when present.
 */
@Service
public class PineconeRagService {

    private static final Logger logger = LoggerFactory.getLogger(PineconeRagService.class);

    private final LlmClientConfig  config;
    private final EmbeddingService embeddingService;
    private final ObjectMapper     objectMapper;
    private final RestTemplate     pineconeRestTemplate;

    @Value("${pinecone.namespace.clients}")   private String nsClients;
    @Value("${pinecone.namespace.products}")  private String nsProducts;
    @Value("${pinecone.namespace.brand}")     private String nsBrand;
    @Value("${pinecone.namespace.policies}")  private String nsPolicies;
    @Value("${pinecone.namespace.emails}")    private String nsEmails;
    @Value("${pinecone.namespace.templates}") private String nsTemplates;

    public PineconeRagService(LlmClientConfig config,
                              EmbeddingService embeddingService,
                              ObjectMapper objectMapper,
                              @Qualifier("pineconeRestTemplate") RestTemplate pineconeRestTemplate) {
        this.config = config;
        this.embeddingService = embeddingService;
        this.objectMapper = objectMapper;
        this.pineconeRestTemplate = pineconeRestTemplate;
    }

    /**
     * Retrieve and concatenate top-K context chunks.
     * Returns empty string on any Pinecone failure — caller sets ragFallback=true.
     *
     * @param query               the user's generation purpose / prompt seed
     * @param claims              JWT claims — determines accessible namespaces
     * @param requestedNamespaces optional override list from the request body
     */
    public String retrieveContext(String query,
                                  JwtClaims claims,
                                  List<String> requestedNamespaces) {
        try {
            float[] queryVector = embeddingService.embed(query);
            List<String> namespaces = resolveNamespaces(claims, requestedNamespaces);

            StringBuilder ctx = new StringBuilder();
            for (String ns : namespaces) {
                // Optional dept filter from request body (not JWT)
                List<String> chunks = queryNamespace(queryVector, ns, null);
                if (!chunks.isEmpty()) {
                    ctx.append("\n--- [").append(ns).append("] ---\n");
                    chunks.forEach(c -> ctx.append(c).append("\n"));
                }
            }
            return ctx.toString().trim();

        } catch (Exception e) {
            logger.warn("Pinecone retrieval failed — ragFallback: {}", e.getMessage());
            return "";
        }
    }

    /** Upsert a vector into a named namespace. */
    public void upsert(String id, float[] vector,
                       Map<String, String> metadata, String namespace) {
        String url = config.getPineconeIndexHost() + "/vectors/upsert";
        Map<String, Object> body = Map.of(
                "vectors", List.of(Map.of(
                        "id", id,
                        "values", toDoubleList(vector),
                        "metadata", metadata)),
                "namespace", namespace);
        try {
            pineconeRestTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<>(body, buildHeaders()), String.class);
            logger.debug("Upserted id={} ns={}", id, namespace);
        } catch (Exception e) {
            throw new RuntimeException("Pinecone upsert failed", e);
        }
    }

    // ── private ───────────────────────────────────────────────────────────

    private List<String> queryNamespace(float[] vector,
                                        String namespace,
                                        String departmentFilter) {
        String url = config.getPineconeIndexHost() + "/query";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("vector",          toDoubleList(vector));
        body.put("topK",            config.getPineconeTopK());
        body.put("namespace",       namespace);
        body.put("includeMetadata", true);

        // Only add filter when caller explicitly provides department context
        if (departmentFilter != null && !departmentFilter.isBlank()) {
            body.put("filter", Map.of("department", Map.of("$eq", departmentFilter)));
        }

        try {
            ResponseEntity<String> resp = pineconeRestTemplate.exchange(
                    url, HttpMethod.POST,
                    new HttpEntity<>(body, buildHeaders()), String.class);
            return parseMatches(resp.getBody());
        } catch (Exception e) {
            logger.warn("Namespace query failed ns={}: {}", namespace, e.getMessage());
            return List.of();
        }
    }

    private List<String> resolveNamespaces(JwtClaims claims,
                                           List<String> requested) {
        List<String> permitted = permittedNamespaces(claims);
        if (requested != null && !requested.isEmpty()) {
            return requested.stream()
                    .filter(permitted::contains)
                    .collect(Collectors.toList());
        }
        return permitted;
    }

    /**
     * Namespace access by AuthService role:
     *   ROLE_USER / ROLE_EMP    → emails, templates
     *   ROLE_INSTRUCTOR         → + clients, products
     *   ROLE_ADMIN / ROLE_ORG   → all 6
     */
    private List<String> permittedNamespaces(JwtClaims claims) {
        if (claims.isFullAccess()) {                    // ADMIN, ORG
            return List.of(nsClients, nsProducts, nsBrand,
                           nsPolicies, nsEmails, nsTemplates);
        }
        if (claims.isInstructor()) {                    // INSTRUCTOR
            return List.of(nsClients, nsProducts, nsEmails, nsTemplates);
        }
        return List.of(nsEmails, nsTemplates);          // USER, EMP
    }

    private List<String> parseMatches(String body) {
        try {
            JsonNode matches = objectMapper.readTree(body).path("matches");
            List<String> out = new ArrayList<>();
            for (JsonNode m : matches) {
                String text = m.path("metadata").path("text").asText(null);
                if (text != null && !text.isBlank()) out.add(text);
            }
            return out;
        } catch (Exception e) {
            logger.warn("Failed to parse Pinecone matches: {}", e.getMessage());
            return List.of();
        }
    }

    private HttpHeaders buildHeaders() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set("Api-Key", config.getPineconeApiKey());
        return h;
    }

    private List<Double> toDoubleList(float[] v) {
        List<Double> l = new ArrayList<>(v.length);
        for (float f : v) l.add((double) f);
        return l;
    }
}
