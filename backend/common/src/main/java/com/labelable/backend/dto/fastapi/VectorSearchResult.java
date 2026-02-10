package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record VectorSearchResult(
        String id,
        Double score,
        String text,
        @JsonProperty("country_code")
        String countryCode,
        @JsonProperty("file_name")
        String fileName,
        @JsonProperty("doc_id")
        String docId,
        @JsonProperty("chunk_id")
        Integer chunkId,
        @JsonProperty("source_url")
        String sourceUrl,
        Map<String, Object> metadata
) { }
