package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RegulationSearchDocument(
        String title,
        @JsonProperty("file_name")
        String fileName,
        String url,
        @JsonProperty("download_url")
        String downloadUrl,
        String description,
        @JsonProperty("credibility_score")
        Double credibilityScore
) { }
