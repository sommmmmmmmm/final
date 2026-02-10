package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentMatchItem(
        @JsonProperty("tavily_doc_id")
        Long tavilyDocId,
        @JsonProperty("s3_doc_id")
        Long s3DocId,
        Double similarity,
        @JsonProperty("match_type")
        String matchType
) { }
