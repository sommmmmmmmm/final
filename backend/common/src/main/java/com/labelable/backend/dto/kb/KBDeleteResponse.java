package com.labelable.backend.dto.kb;

import com.fasterxml.jackson.annotation.JsonProperty;

public record KBDeleteResponse(
        @JsonProperty("deleted_versions")
        int deletedVersions
) {
}
