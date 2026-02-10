package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentUploadResponse(
        @JsonProperty("country_code")
        String countryCode,
        @JsonProperty("uploaded")
        List<String> uploaded,
        @JsonProperty("failed")
        List<String> failed,
        String message
) { }
