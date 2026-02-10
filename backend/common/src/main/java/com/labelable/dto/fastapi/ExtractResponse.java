package com.labelable.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * FastAPI /extract 엔드포인트 응답 DTO
 * OpenAPI 스펙과 완전히 일치
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExtractResponse {
    
    /**
     * 소스별 추출된 필드들
     * 예: {
     *   "lemon_product_base.docx": { "제품명": "레몬탄산음료 베이스" },
     *   "product_data.xlsx": { "제품명": "Lemon Sparkling Drink" }
     * }
     */
    @JsonProperty("per_source_fields")
    private Map<String, Map<String, Object>> perSourceFields;
    
    /**
     * 소스별 필드 출처 정보
     * 예: {
     *   "lemon_product_base.docx": { 
     *     "제품명": ["lemon_product_base.docx:paragraph_1"] 
     *   },
     *   "product_data.xlsx": { 
     *     "제품명": ["product_data.xlsx:sheet_제품COA_기본정보"] 
     *   }
     * }
     */
    @JsonProperty("per_source_provenance")
    private Map<String, Map<String, List<String>>> perSourceProvenance;
    
    /**
     * 추출 통계 (선택적)
     */
    private ExtractionStats stats;
    
    /**
     * 에러 정보 (선택적)
     */
    private List<ExtractionError> errors;
    
    // ===== 중첩 클래스들 =====
    
    /**
     * 추출 통계
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExtractionStats {
        /**
         * 처리된 파일 수
         */
        @JsonProperty("total_files")
        private Integer totalFiles;
        
        /**
         * 추출된 필드 수
         */
        @JsonProperty("total_fields")
        private Integer totalFields;
        
        /**
         * 소스별 필드 수
         */
        @JsonProperty("fields_per_source")
        private Map<String, Integer> fieldsPerSource;
        
        /**
         * 처리 시간 (초)
         */
        @JsonProperty("processing_time")
        private Double processingTime;
    }
    
    /**
     * 추출 에러
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExtractionError {
        /**
         * 에러가 발생한 파일명
         */
        private String source;
        
        /**
         * 에러 메시지
         */
        private String message;
        
        /**
         * 에러 타입
         */
        private String type;
    }
    
    // ===== 편의 메서드 =====
    
    /**
     * 전체 소스 개수
     */
    public int getSourceCount() {
        return perSourceFields != null ? perSourceFields.size() : 0;
    }
    
    /**
     * 전체 필드 개수 (중복 포함)
     */
    public int getTotalFieldCount() {
        if (perSourceFields == null) return 0;
        return perSourceFields.values().stream()
                .mapToInt(fields -> fields != null ? fields.size() : 0)
                .sum();
    }
    
    /**
     * 특정 소스의 필드 가져오기
     */
    public Map<String, Object> getFieldsForSource(String sourceName) {
        return perSourceFields != null ? perSourceFields.get(sourceName) : null;
    }
    
    /**
     * 특정 소스의 출처 정보 가져오기
     */
    public Map<String, List<String>> getProvenanceForSource(String sourceName) {
        return perSourceProvenance != null ? perSourceProvenance.get(sourceName) : null;
    }
    
    /**
     * 에러 발생 여부
     */
    public boolean hasErrors() {
        return errors != null && !errors.isEmpty();
    }
}