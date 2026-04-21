package com.emailservice.controller;

import com.emailservice.dto.BulkEmailGenerationRequest;
import com.emailservice.dto.BulkEmailGenerationResponse;
import com.emailservice.dto.EmailGenerationRequest;
import com.emailservice.dto.EmailGenerationResponse;
import com.emailservice.model.EmailLog;
import com.emailservice.model.JwtClaims;
import com.emailservice.model.Roles;
import com.emailservice.repository.EmailLogRepository;
import com.emailservice.service.EmailGenerationService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * Email generation endpoints.
 *
 * Role access matrix (AuthService RoleName):
 *   POST /generate   → all authenticated roles
 *   POST /bulk       → ROLE_INSTRUCTOR, ROLE_ADMIN, ROLE_ORG
 *   GET  /history    → own records (USER/EMP) | all records (ADMIN/ORG/INSTRUCTOR)
 *
 * Principal is always {@link JwtClaims} set by JwtAuthFilter.
 * Subject = email or phone (whatever was used at login in AuthService).
 */
@RestController
@RequestMapping("/api/v1/emails")
public class EmailController {

    private static final Logger logger = LoggerFactory.getLogger(EmailController.class);

    private final EmailGenerationService emailGenerationService;
    private final EmailLogRepository     emailLogRepository;

    public EmailController(EmailGenerationService emailGenerationService,
                           EmailLogRepository emailLogRepository) {
        this.emailGenerationService = emailGenerationService;
        this.emailLogRepository     = emailLogRepository;
    }

    // ── Single generation — all authenticated roles ───────────────────────

    @PostMapping("/generate")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<EmailGenerationResponse> generate(
            @Valid @RequestBody EmailGenerationRequest request,
            @AuthenticationPrincipal JwtClaims claims) {

        logger.info("Generate: subject={} userId={} roles={}",
                claims.getSubject(), claims.getUserId(), claims.getRoles());

        return ResponseEntity.ok(emailGenerationService.generate(request, claims));
    }

    // ── Bulk — INSTRUCTOR, ADMIN, ORG only ───────────────────────────────

    @PostMapping("/bulk")
    @PreAuthorize(Roles.HAS_BULK_ACCESS)
    public ResponseEntity<BulkEmailGenerationResponse> generateBulk(
            @Valid @RequestBody BulkEmailGenerationRequest request,
            @AuthenticationPrincipal JwtClaims claims) {

        logger.info("Bulk generate: subject={} count={}",
                claims.getSubject(), request.getRequests().size());

        return ResponseEntity.ok(emailGenerationService.generateBulk(request, claims));
    }

    // ── History — scoped by role ──────────────────────────────────────────

    @GetMapping("/history")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<EmailLog>> history(
            @AuthenticationPrincipal JwtClaims claims,
            @PageableDefault(size = 20) Pageable pageable) {

        Page<EmailLog> page;

        if (claims.isFullAccess() || claims.isInstructor()) {
            // ADMIN, ORG, INSTRUCTOR see all records
            page = emailLogRepository.findAll(pageable);
        } else {
            // ROLE_USER and ROLE_EMP see only their own records
            // subject is email or phone — matches what was stored at generation time
            page = emailLogRepository.findByUserSubjectOrderByCreatedAtDesc(
                    claims.getSubject(), pageable);
        }

        return ResponseEntity.ok(page);
    }

    @GetMapping("/history/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<EmailLog> historyById(
            @PathVariable String id,
            @AuthenticationPrincipal JwtClaims claims) {

        EmailLog entry = emailLogRepository.findById(id)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException(
                        "Log entry not found: " + id));

        boolean isOwner    = entry.getUserSubject().equals(claims.getSubject());
        boolean isElevated = claims.isFullAccess() || claims.isInstructor();

        if (!isOwner && !isElevated) {
            throw new AccessDeniedException("Access denied to log: " + id);
        }

        return ResponseEntity.ok(entry);
    }
}
