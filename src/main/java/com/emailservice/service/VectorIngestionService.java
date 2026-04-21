package com.emailservice.service;

import com.emailservice.model.JwtClaims;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Ingests text documents into Pinecone namespaces.
 * Only callable by ROLE_ADMIN or ROLE_ORG (enforced at controller level).
 */
@Service
public class VectorIngestionService {

    private static final Logger logger =
            LoggerFactory.getLogger(VectorIngestionService.class);

    private static final int CHUNK_SIZE = 400;

    private final EmbeddingService   embeddingService;
    private final PineconeRagService pineconeRagService;

    public VectorIngestionService(EmbeddingService embeddingService,
                                  PineconeRagService pineconeRagService) {
        this.embeddingService   = embeddingService;
        this.pineconeRagService = pineconeRagService;
    }

    /**
     * Chunk, embed, and upsert a single document.
     *
     * @param documentId unique doc identifier
     * @param text       raw text content
     * @param namespace  target Pinecone namespace
     * @param metadata   extra key-value metadata
     * @param claims     caller JWT claims (userId + subject stored in metadata)
     */
    public void ingest(String documentId, String text, String namespace,
                       Map<String, String> metadata, JwtClaims claims) {
        logger.info("Ingesting documentId={} ns={} by subject={}",
                documentId, namespace, claims.getSubject());

        List<String> chunks = chunkText(text);
        logger.debug("Document {} → {} chunks", documentId, chunks.size());

        for (int i = 0; i < chunks.size(); i++) {
            String  chunkId = documentId + "_chunk_" + i;
            float[] vector  = embeddingService.embed(chunks.get(i));

            Map<String, String> chunkMeta = new LinkedHashMap<>(
                    metadata != null ? metadata : Map.of());
            chunkMeta.put("text",           chunks.get(i));
            chunkMeta.put("document_id",    documentId);
            chunkMeta.put("chunk_index",    String.valueOf(i));
            chunkMeta.put("namespace",      namespace);
            // Store ingester identity from JWT (no department in token)
            if (claims.getSubject() != null) {
                chunkMeta.put("ingested_by", claims.getSubject());
            }
            if (claims.getUserId() != null) {
                chunkMeta.put("ingested_by_id", String.valueOf(claims.getUserId()));
            }

            pineconeRagService.upsert(chunkId, vector, chunkMeta, namespace);
        }

        logger.info("Ingestion done: documentId={} chunks={} ns={}",
                documentId, chunks.size(), namespace);
    }

    /** Batch ingest — returns documentId → SUCCESS/FAILED map. */
    public Map<String, String> ingestBatch(List<IngestionItem> items,
                                           JwtClaims claims) {
        Map<String, String> results = new LinkedHashMap<>();
        for (IngestionItem item : items) {
            try {
                ingest(item.getDocumentId(), item.getText(),
                       item.getNamespace(), item.getMetadata(), claims);
                results.put(item.getDocumentId(), "SUCCESS");
            } catch (Exception e) {
                logger.error("Failed to ingest {}: {}", item.getDocumentId(), e.getMessage());
                results.put(item.getDocumentId(), "FAILED: " + e.getMessage());
            }
        }
        return results;
    }

    /** Scheduled ingestion placeholder — runs at 2 AM daily by default. */
    @Scheduled(cron = "${ingestion.schedule.cron:0 0 2 * * ?}")
    public void scheduledIngestionJob() {
        logger.info("Scheduled ingestion triggered — add data-source polling here");
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private List<String> chunkText(String text) {
        if (text == null || text.isBlank()) return List.of();
        List<String> chunks   = new ArrayList<>();
        String[] sentences    = text.split("(?<=[.!?])\\s+");
        StringBuilder current = new StringBuilder();
        for (String s : sentences) {
            if (current.length() + s.length() > CHUNK_SIZE && !current.isEmpty()) {
                chunks.add(current.toString().trim());
                current = new StringBuilder();
            }
            current.append(s).append(" ");
        }
        if (!current.isEmpty()) chunks.add(current.toString().trim());
        return chunks.isEmpty() ? List.of(text) : chunks;
    }

    @lombok.Data
    @lombok.Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class IngestionItem {
        private String documentId;
        private String text;
        private String namespace;
        private Map<String, String> metadata;
    }
}
