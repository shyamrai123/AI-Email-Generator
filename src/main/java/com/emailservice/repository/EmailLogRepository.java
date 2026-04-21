package com.emailservice.repository;

import com.emailservice.model.EmailLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

@Repository
public interface EmailLogRepository extends JpaRepository<EmailLog, String> {

    /** Used by ROLE_USER and ROLE_EMP — own records only. */
    Page<EmailLog> findByUserSubjectOrderByCreatedAtDesc(String userSubject, Pageable pageable);

    /** Used for analytics / admin queries by userId. */
    List<EmailLog> findByUserId(Long userId);

    /** Time-range queries for reporting. */
    List<EmailLog> findByCreatedAtBetween(Instant from, Instant to);

    long countByCreatedAtBetween(Instant from, Instant to);
}
