package com.labelable.backend.dto.country;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CountryRequest(
        String name,
        String code,
        @JsonProperty("status")
        String status
) {
}
