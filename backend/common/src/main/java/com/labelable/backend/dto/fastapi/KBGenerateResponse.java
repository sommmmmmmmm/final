package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public record KBGenerateResponse(
        @JsonProperty("country_id")
        Long countryId,
        Integer version,
        @JsonProperty("generated_at")
        String generatedAt,
        @JsonProperty("kb_json")
        JsonNode kbJson
) { }
