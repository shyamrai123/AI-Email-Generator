package com.emailservice.util;

import com.emailservice.dto.EmailGenerationRequest;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Constructs LLM prompts with injected RAG context.
 */
@Component
public class PromptBuilder {

    private static final String SYSTEM_PROMPT = """
            You are an expert email copywriter. You write clear, concise, and effective emails.
            Always respond with a valid JSON object only — no markdown, no code fences, no extra text.

            Required JSON structure:
            {
              "subject": "<email subject line>",
              "body": "<full email body>",
              "tone_used": "<tone descriptor>",
              "word_count": <integer>,
              "spam_score": <float 0.0-1.0>
            }
            """;

    public String buildSystemPrompt() {
        return SYSTEM_PROMPT;
    }

    /**
     * Build the user-turn prompt, injecting RAG context when available.
     */
    public String buildUserPrompt(EmailGenerationRequest request, String ragContext) {
        StringBuilder sb = new StringBuilder();

        // Inject RAG context if present
        if (ragContext != null && !ragContext.isBlank()) {
            sb.append("## Relevant Context (use this to personalise the email)\n")
              .append(ragContext)
              .append("\n\n");
        }

        sb.append("## Email Generation Task\n");
        sb.append("Purpose: ").append(request.getPurpose()).append("\n");

        if (isSet(request.getRecipientContext())) {
            sb.append("Recipient: ").append(request.getRecipientContext()).append("\n");
        }
        if (isSet(request.getTone())) {
            sb.append("Desired tone: ").append(request.getTone()).append("\n");
        }
        if (isSet(request.getDepartment())) {
            sb.append("Sending department: ").append(request.getDepartment()).append("\n");
        }
        if (request.getTargetWordCount() != null) {
            sb.append("Approximate word count: ").append(request.getTargetWordCount()).append("\n");
        }
        if (isSet(request.getAdditionalInstructions())) {
            sb.append("Additional instructions: ").append(request.getAdditionalInstructions()).append("\n");
        }

        // Inject any extra key-value context
        if (request.getContextVariables() != null && !request.getContextVariables().isEmpty()) {
            sb.append("\n## Additional Variables\n");
            for (Map.Entry<String, String> entry : request.getContextVariables().entrySet()) {
                sb.append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
            }
        }

        sb.append("\nRespond with the JSON object only.");
        return sb.toString();
    }

    private boolean isSet(String value) {
        return value != null && !value.isBlank();
    }
}
