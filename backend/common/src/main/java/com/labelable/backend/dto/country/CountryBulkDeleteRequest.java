package com.labelable.backend.dto.country;

import java.util.List;

public record CountryBulkDeleteRequest(
        List<Long> ids
) {
}
