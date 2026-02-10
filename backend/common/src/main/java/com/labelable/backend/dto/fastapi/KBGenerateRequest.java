package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record KBGenerateRequest(
        @JsonProperty("country_id")
        Long countryId,
        List<KBGenerateDocument> documents
) { }
