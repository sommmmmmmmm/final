package com.labelable.backend.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;

public record KBGenerateDocument(
        @JsonProperty("doc_id")
        Long docId,
        String title,
        @JsonProperty("s3_path")
        String s3Path
) { }
