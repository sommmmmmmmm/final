package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TavilyDocumentReviewRequest(
        @JsonProperty("rejection_reason") String rejectionReason) {
}
