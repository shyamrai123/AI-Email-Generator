package com.emailservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailGenerationResponse {

    private String subject;
    private String body;
    private String toneUsed;
    private Integer wordCount;
    private Double spamScore;

    /** True when the LLM was called without RAG context (Pinecone unavailable) */
    private boolean ragFallback;

    private String generatedBy;
    private String model;
    private long latencyMs;
}
