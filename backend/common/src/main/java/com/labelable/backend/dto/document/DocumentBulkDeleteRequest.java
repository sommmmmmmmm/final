package com.labelable.backend.dto.document;

import java.util.List;

public record DocumentBulkDeleteRequest(
        List<Long> ids
) {
}
