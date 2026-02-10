package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.labelable.backend.dto.document.TavilyDocumentDto;

import java.util.List;

public record TavilySearchResponse(
        @JsonProperty("country_code")
        String countryCode,
        @JsonProperty("crawled_at")
        String crawledAt,
        List<TavilyDocumentDto> documents
) { }
