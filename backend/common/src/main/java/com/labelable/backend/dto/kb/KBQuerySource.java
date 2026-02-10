package com.labelable.backend.dto.kb;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record KBQuerySource(
        String id,
        String url,
        Double score,
        @JsonProperty("snippet")
        String snippet
) {
}
