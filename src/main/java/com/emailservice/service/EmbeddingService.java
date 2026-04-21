package com.emailservice.service;

import com.emailservice.config.LlmClientConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Generates dense vector embeddings using the HuggingFace Inference API
 * (sentence-transformers/all-MiniLM-L6-v2 -> 384-dimensional vectors).
 */
@Slf4j
@Service
public class EmbeddingService {

    private final LlmClientConfig config;
    private final ObjectMapper objectMapper;
    private final RestTemplate hfRestTemplate;

    public EmbeddingService(LlmClientConfig config,
                            ObjectMapper objectMapper,
                            @Qualifier("hfRestTemplate") RestTemplate hfRestTemplate) {
        this.config = config;
        this.objectMapper = objectMapper;
        this.hfRestTemplate = hfRestTemplate;
    }

    /**
     * Embed a single text string.
     * @return float array of length 384
     */
    public float[] embed(String text) {
        String url = config.getHfBaseUrl() + "/" + config.getHfModel();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(config.getHfApiKey());

        Map<String, Object> body = Map.of("inputs", text);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response =
                    hfRestTemplate.exchange(url, HttpMethod.POST, entity, String.class);

            JsonNode root = objectMapper.readTree(response.getBody());
            // HF returns [[v1, v2, ...]] for feature-extraction pipeline
            JsonNode vectorNode = root.isArray() && root.get(0).isArray()
                    ? root.get(0)
                    : root;

            float[] vector = new float[vectorNode.size()];
            for (int i = 0; i < vectorNode.size(); i++) {
                vector[i] = (float) vectorNode.get(i).asDouble();
            }
            log.debug("Embedded {} chars -> {} dims", text.length(), vector.length);
            return vector;

        } catch (Exception e) {
            log.error("HuggingFace embedding failed: {}", e.getMessage(), e);
            throw new RuntimeException("Embedding generation failed: " + e.getMessage(), e);
        }
    }

    /**
     * Embed multiple texts in one API call (batch).
     */
    public List<float[]> embedBatch(List<String> texts) {
        String url = config.getHfBaseUrl() + "/" + config.getHfModel();

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(config.getHfApiKey());

        Map<String, Object> body = Map.of("inputs", texts);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response =
                    hfRestTemplate.exchange(url, HttpMethod.POST, entity, String.class);

            JsonNode root = objectMapper.readTree(response.getBody());
            return parseEmbeddingMatrix(root);

        } catch (Exception e) {
            log.error("HuggingFace batch embedding failed: {}", e.getMessage(), e);
            throw new RuntimeException("Batch embedding generation failed: " + e.getMessage(), e);
        }
    }

    private List<float[]> parseEmbeddingMatrix(JsonNode root) {
        List<float[]> result = new ArrayList<>();
        JsonNode matrix = (root.isArray() && root.size() > 0 && root.get(0).isArray()) ? root : root;
        for (JsonNode row : matrix) {
            float[] vec = new float[row.size()];
            for (int i = 0; i < row.size(); i++) {
                vec[i] = (float) row.get(i).asDouble();
            }
            result.add(vec);
        }
        return result;
    }
}
