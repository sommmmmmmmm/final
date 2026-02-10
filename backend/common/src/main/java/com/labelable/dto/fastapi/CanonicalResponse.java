package com.labelable.dto.fastapi;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * FastAPI /canonical 엔드포인트 응답 DTO
 * OpenAPI 스펙과 완전히 일치
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CanonicalResponse {
    
    /**
     * 필드 매핑 정보
     * 예: { "제품명": ["lemon_product_base.docx.제품명", "product_data.xlsx.제품명"] }
     */
    private Map<String, List<String>> mapping;
    
    /**
     * 일관성 검사 결과
     */
    private Consistency consistency;
    
    /**
     * Canonical 레코드 (병합된 최종 데이터)
     */
    private Canonical canonical;
    
    /**
     * 필드별 태그
     * 예: { "제품명": ["일반 정보"], "원료규격서목록": ["원료 정보"] }
     */
    @JsonProperty("field_tags")
    private Map<String, List<String>> fieldTags;
    
    /**
     * PDF 보고서 경로
     * 예: "outputs/temp/report_20251209_ab12cd34.pdf"
     */
    @JsonProperty("pdf_report")
    private String pdfReport;
    
    /**
     * PDF URL (S3 Presigned URL)
     */
    @JsonProperty("pdf_url")
    private String pdfUrl;
    
    /**
     * PDF 생성 에러 (있을 경우)
     */
    @JsonProperty("pdf_error")
    private String pdfError;
    
    // ===== 중첩 클래스들 =====
    
    /**
     * 일관성 검사 결과
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Consistency {
        /**
         * 상태: CONSISTENT, INCONSISTENT, PARTIAL
         */
        private String status;
        
        /**
         * 불일치 목록
         */
        private List<Diff> diffs;
    }
    
    /**
     * 불일치 정보
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Diff {
        /**
         * 불일치 필드명
         */
        private String field;
        
        /**
         * 소스별 값
         * 예: { "lemon_product_base.docx": "레몬탄산음료 베이스", 
         *       "product_data.xlsx": "Lemon Sparkling Drink" }
         */
        private Map<String, Object> values;
        
        /**
         * 단위 불일치 여부
         */
        @JsonProperty("unit_mismatch")
        private Boolean unitMismatch;
        
        /**
         * 제안된 값
         */
        @JsonProperty("suggested_value")
        private Object suggestedValue;
        
        /**
         * 선택 이유
         */
        private String rationale;
    }
    
    /**
     * Canonical 레코드 (병합된 최종 데이터)
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Canonical {
        /**
         * 스키마 버전
         */
        @JsonProperty("schema_version")
        private String schemaVersion;
        
        /**
         * 병합된 최종 필드들
         * 예: { "제품명": "레몬탄산음료 베이스", 
         *       "배치번호": "L250101A-EU",
         *       "원료규격서목록": [...] }
         */
        private Map<String, Object> fields;
        
        /**
         * 각 필드의 출처 정보
         * 예: { "제품명": ["lemon_product_base.docx:paragraph_1"],
         *       "배치번호": ["product_data.xlsx:sheet_제품COA_기본정보"] }
         */
        private Map<String, List<String>> provenance;
        
        /**
         * 해결 정책
         */
        @JsonProperty("resolution_policy")
        private String resolutionPolicy;
    }
    
    // ===== 편의 메서드 =====
    
    /**
     * 불일치 필드 개수 반환
     */
    public int getInconsistentFieldCount() {
        if (consistency == null || consistency.getDiffs() == null) {
            return 0;
        }
        return consistency.getDiffs().size();
    }
    
    /**
     * 전체 필드 개수 반환
     */
    public int getTotalFieldCount() {
        if (canonical == null || canonical.getFields() == null) {
            return 0;
        }
        return canonical.getFields().size();
    }
    
    /**
     * 일관성 상태 확인
     */
    public boolean isConsistent() {
        return consistency != null && "CONSISTENT".equals(consistency.getStatus());
    }
    
    /**
     * PDF 생성 성공 여부
     */
    public boolean hasPdf() {
        return pdfReport != null && !pdfReport.isEmpty();
    }
}