package com.labelable.backend.dto.document;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RegulationDocumentDto(
        Long id,
        @JsonProperty("country_id")
        Long countryId,
        @JsonProperty("tavily_doc_id")
        Long tavilyDocId,
        @JsonProperty("file_name")
        String fileName,
        @JsonProperty("s3_path")
        String s3Path,
        String status,
        @JsonProperty("uploaded_at")
        String uploadedAt
) { }
