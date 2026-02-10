package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.labelable.backend.dto.document.RegulationDocumentDto;
import com.labelable.backend.dto.document.TavilyDocumentDto;

import java.util.List;

public record DocumentMatchRequest(
        @JsonProperty("tavily_docs")
        List<TavilyDocumentDto> tavilyDocs,
        @JsonProperty("s3_docs")
        List<RegulationDocumentDto> s3Docs
) { }
