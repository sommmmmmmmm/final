package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RegulationSearchRequest(
        String country,
        @JsonProperty("max_results")
        Integer maxResults,
        @JsonProperty("search_depth")
        String searchDepth,
        @JsonProperty("use_llm_optimization")
        Boolean useLlmOptimization
) { }
