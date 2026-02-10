package com.labelable.backend.dto.kb;

import java.util.List;

public record KBQueryResponse(
        String answer,
        List<KBQuerySource> sources
) {
}
