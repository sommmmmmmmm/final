package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DocumentDeleteResponse(
        @JsonProperty("deleted_tavily_docs")
        int deletedTavilyDocs,
        @JsonProperty("deleted_regulation_docs")
        int deletedRegulationDocs,
        @JsonProperty("deleted_matches")
        int deletedMatches
) {
}
