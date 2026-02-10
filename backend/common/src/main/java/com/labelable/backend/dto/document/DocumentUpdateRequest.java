package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DocumentUpdateRequest(
        @JsonProperty("title")
        String title
) {
}
