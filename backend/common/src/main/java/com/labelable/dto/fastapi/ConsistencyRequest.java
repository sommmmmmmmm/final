package com.labelable.dto.fastapi;

import lombok.Builder;
import lombok.Data;
import java.util.List;
import java.util.Map;

@Data
@Builder
public class ConsistencyRequest {
    private Map<String, Object> perSourceFields;
    private Map<String, Object> perSourceProvenance;
    
    @Builder.Default
    private String schemasPath = "configs/sections.yaml";
    
    private Map<String, Object> tolerance;
    private List<String> priority;
}