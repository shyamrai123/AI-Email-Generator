package com.emailservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkEmailGenerationRequest {

    @NotEmpty(message = "At least one request is required")
    @Size(max = 50, message = "Bulk limit is 50 emails per request")
    @Valid
    private List<EmailGenerationRequest> requests;

    /** Stop processing if any single generation fails */
    private boolean failFast;
}
