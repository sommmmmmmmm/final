package com.labelable.backend.dto.kb;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public record KBVersionResponse(
        Long id,
        @JsonProperty("country_id")
        Long countryId,
        Integer version,
        @JsonProperty("kb_json")
        JsonNode kbJson,
        @JsonProperty("created_at")
        String createdAt
) { }
