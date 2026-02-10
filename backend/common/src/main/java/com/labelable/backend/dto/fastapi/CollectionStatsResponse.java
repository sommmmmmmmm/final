package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CollectionStatsResponse(
        @JsonProperty("total_documents")
        Long totalDocuments,
        @JsonProperty("total_vectors")
        Long totalVectors,
        Map<String, Object> collections
) { }
