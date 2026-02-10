package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;

public record TavilySearchRequest(
        @JsonProperty("country_code")
        String countryCode,
        @JsonProperty("max_results")
        Integer maxResults
) { }
