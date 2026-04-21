package com.emailservice.controller;

import com.emailservice.model.JwtClaims;
import com.emailservice.model.Roles;
import com.emailservice.service.VectorIngestionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Document ingestion into Pinecone — restricted to ROLE_ADMIN and ROLE_ORG.
 */
@RestController
@RequestMapping("/api/v1/ingestion")
@PreAuthorize(Roles.HAS_FULL_ACCESS)
public class IngestionController {

    private static final Logger logger = LoggerFactory.getLogger(IngestionController.class);

    private final VectorIngestionService ingestionService;

    public IngestionController(VectorIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/document")
    public ResponseEntity<Map<String, String>> ingestDocument(
            @Valid @RequestBody IngestDocumentRequest request,
            @AuthenticationPrincipal JwtClaims claims) {

        logger.info("Ingest: id={} ns={} by={}", request.getDocumentId(),
                request.getNamespace(), claims.getSubject());

        ingestionService.ingest(request.getDocumentId(), request.getText(),
                request.getNamespace(), request.getMetadata(), claims);

        return ResponseEntity.ok(Map.of(
                "status",     "SUCCESS",
                "documentId", request.getDocumentId(),
                "namespace",  request.getNamespace()));
    }

    @PostMapping("/batch")
    public ResponseEntity<Map<String, String>> ingestBatch(
            @Valid @RequestBody IngestBatchRequest request,
            @AuthenticationPrincipal JwtClaims claims) {

        logger.info("Batch ingest: {} docs by={}",
                request.getItems().size(), claims.getSubject());

        return ResponseEntity.ok(
                ingestionService.ingestBatch(request.getItems(), claims));
    }

    // ── Request DTOs ──────────────────────────────────────────────────────

    @Data
    public static class IngestDocumentRequest {
        @NotBlank private String documentId;
        @NotBlank private String text;
        @NotBlank private String namespace;
        private Map<String, String> metadata;
    }

    @Data
    public static class IngestBatchRequest {
        @NotEmpty private List<VectorIngestionService.IngestionItem> items;
    }
}
