package com.emailservice.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * Audit record for every email generation request.
 *
 * userSubject stores the JWT "sub" claim (email or phone),
 * matching whatever the user logged in with via AuthService.
 * userId stores the numeric "id" claim for FK lookups.
 */
@Entity
@Table(name = "email_logs", indexes = {
        @Index(name = "idx_email_logs_subject",    columnList = "user_subject"),
        @Index(name = "idx_email_logs_user_id",    columnList = "user_id"),
        @Index(name = "idx_email_logs_created_at", columnList = "created_at")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    /** JWT sub claim — email or phone from AuthService. */
    @Column(name = "user_subject", nullable = false)
    private String userSubject;

    /** JWT id claim — numeric userId from AuthService. */
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "purpose", length = 1000)
    private String purpose;

    @Column(name = "subject_line", length = 500)
    private String subject;

    @Column(name = "body", columnDefinition = "TEXT")
    private String body;

    @Column(name = "tone_used", length = 100)
    private String toneUsed;

    @Column(name = "word_count")
    private Integer wordCount;

    @Column(name = "spam_score")
    private Double spamScore;

    @Column(name = "model", length = 100)
    private String model;

    @Column(name = "rag_fallback")
    private boolean ragFallback;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
