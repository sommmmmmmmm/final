package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record TavilyBatchReviewRequest(
        @JsonProperty("document_ids") List<Long> documentIds,
        @JsonProperty("rejection_reason") String rejectionReason) {
}
