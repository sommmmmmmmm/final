package com.labelable.backend.dto.kb;

import com.fasterxml.jackson.annotation.JsonProperty;

public record KBGenerateRequestBody(
        @JsonProperty("document_count")
        Integer documentCount
) {
}
