package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FastApiHealthResponse(
        String status,
        String version
) { }
