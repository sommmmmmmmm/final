package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TavilyDocumentDto(
                Long id,
                String title,
                @JsonProperty("url") String url,
                String summary,
                Double confidence,
                @JsonProperty("review_status") String reviewStatus,
                @JsonProperty("reviewed_at") String reviewedAt,
                @JsonProperty("rejection_reason") String rejectionReason) {
        // 기존 호환성을 위한 생성자
        public TavilyDocumentDto(Long id, String title, String url, String summary, Double confidence) {
                this(id, title, url, summary, confidence, null, null, null);
        }
}
