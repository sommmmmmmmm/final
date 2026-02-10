package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record VectorSearchResponse(
        String query,
        @JsonProperty("country_code")
        String countryCode,
        @JsonProperty("hits")
        @JsonAlias("results")
        List<VectorSearchResult> hits,
        String answer,
        @JsonProperty("answer_sources")
        List<String> answerSources
) { }
