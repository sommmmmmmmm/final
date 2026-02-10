package com.labelable.dto.fastapi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CanonicalRequest {
    private Map<String, Object> perSourceFields;
    private Map<String, Object> perSourceProvenance;
    private String schemasPath;
    private Map<String, Object> tolerance;
    private List<String> priority;
}