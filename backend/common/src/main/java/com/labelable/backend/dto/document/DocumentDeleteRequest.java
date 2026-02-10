package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record DocumentDeleteRequest(
        @JsonProperty("tavily_doc_ids")
        List<Long> tavilyDocIds,
        @JsonProperty("regulation_doc_ids")
        List<Long> regulationDocIds
) {
}
