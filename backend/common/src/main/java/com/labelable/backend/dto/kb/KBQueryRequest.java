package com.labelable.backend.dto.kb;

import com.fasterxml.jackson.annotation.JsonProperty;

public record KBQueryRequest(
        String question,
        @JsonProperty("top_k")
        Integer topK
) {
}
