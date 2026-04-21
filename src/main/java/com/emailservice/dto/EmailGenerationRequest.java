package com.emailservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailGenerationRequest {

    @NotBlank(message = "Purpose is required")
    @Size(max = 500)
    private String purpose;

    /** Target recipient context (name, company, role…) */
    private String recipientContext;

    /** Preferred tone: professional, friendly, formal, persuasive … */
    private String tone;

    /** Department override – resolved from JWT if absent */
    private String department;

    /** Additional free-form instructions for the LLM */
    private String additionalInstructions;

    /** Which RAG namespaces to query (optional – defaults driven by role) */
    private List<String> namespaces;

    /** Key-value pairs injected verbatim into the prompt */
    private Map<String, String> contextVariables;

    /** Desired approximate word count */
    private Integer targetWordCount;
}
