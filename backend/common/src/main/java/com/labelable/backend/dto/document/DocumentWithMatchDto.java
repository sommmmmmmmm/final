package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentWithMatchDto(
        TavilyDocumentDto tavily,
        RegulationDocumentDto s3,
        DocumentMatchItem match,
        @JsonProperty("review_status")
        String reviewStatus
) { }
