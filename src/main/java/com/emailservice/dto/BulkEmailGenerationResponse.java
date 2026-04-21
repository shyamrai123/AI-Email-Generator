package com.emailservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BulkEmailGenerationResponse {

    private int total;
    private int succeeded;
    private int failed;
    private List<EmailGenerationResponse> results;
    private List<String> errors;
    private long totalLatencyMs;
}
