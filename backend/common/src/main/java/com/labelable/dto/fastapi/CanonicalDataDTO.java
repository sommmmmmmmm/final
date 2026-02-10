package com.labelable.dto.fastapi;

import lombok.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Canonical 데이터 관련 DTO
 */
public class CanonicalDataDTO {

    /**
     * Canonical 생성 요청
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateRequest {
        private Long projectId;
        private Long pipelineId;
        
        /**
         * FastAPI에 전달할 데이터 (Extract 결과)
         */
        private Map<String, Object> perSourceFields;
        private Map<String, Object> perSourceProvenance;
        
        /**
         * 필터링 옵션: 빈 값 제거 여부
         */
        @Builder.Default
        private Boolean filterEmptyValues = true;
        
        /**
         * 제외할 필드명 리스트 (예: ["metadata", "internal_id"])
         */
        private List<String> excludeFields;
    }

    /**
     * Canonical 응답 (FastAPI 결과 + DB 정보)
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Response {
        private Long id;
        private Long projectId;
        private Long pipelineId;
        
        /**
         * FastAPI canonical.fields
         * 병합된 최종 필드들: { "제품명": "레몬탄산음료", "배치번호": "L250101A" }
         */
        private Map<String, Object> canonicalFields;
        
        /**
         * FastAPI canonical.provenance
         * 각 필드의 출처: { "제품명": ["file.docx:paragraph_1"] }
         */
        private Map<String, List<String>> provenance;
        
        /**
         * FastAPI consistency.diffs
         * 불일치 정보 리스트
         */
        private List<ConsistencyDiff> consistencyDiffs;
        
        /**
         * FastAPI field_tags
         * 필드별 태그: { "제품명": ["일반 정보"] }
         */
        private Map<String, List<String>> fieldTags;
        
        /**
         * ID가 부여된 섹션 목록 (내부 처리)
         */
        private List<CanonicalSection> sections;
        
        /**
         * S3 저장 경로
         */
        private String jsonS3Path;
        private String pdfS3Path;
        
        /**
         * 다운로드 URL (Presigned, 24시간 유효)
         */
        private String jsonDownloadUrl;
        private String pdfDownloadUrl;
        
        /**
         * 통계
         */
        private Integer totalFields;
        private Integer inconsistentFields;
        private Integer sourceCount;
        
        /**
         * 승인 정보
         */
        private String approvalStatus;
        private LocalDateTime approvedAt;
        private String approvedBy;
        private String approvalComment;
        
        private Integer version;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    /**
     * FastAPI consistency.diffs 구조
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ConsistencyDiff {
        /**
         * 불일치 필드명
         */
        private String field;
        
        /**
         * 소스별 값: { "file1.docx": "값1", "file2.xlsx": "값2" }
         */
        private Map<String, String> values;
        
        /**
         * 단위 불일치 여부
         */
        private Boolean unitMismatch;
        
        /**
         * 제안된 값 (FastAPI가 선택한 최종 값)
         */
        private String suggestedValue;
        
        /**
         * 선택 이유
         */
        private String rationale;
    }

    /**
     * ID가 부여된 Canonical 섹션 (내부 처리용)
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CanonicalSection {
        /**
         * 고유 섹션 ID: sec_001, sec_002, ...
         */
        private String sectionId;
        
        /**
         * 필드명 (canonical.fields의 키)
         */
        private String fieldName;
        
        /**
         * 병합된 최종 값
         */
        private String value;
        
        /**
         * 출처 리스트 (canonical.provenance에서)
         */
        private List<String> provenance;
        
        /**
         * 태그 (field_tags에서)
         */
        private List<String> tags;
        
        /**
         * 불일치 여부
         */
        private Boolean hasConflict;
        
        /**
         * PDF 페이지 매핑 정보 (향후 확장)
         */
        private Integer pdfPage;
        private Map<String, Object> pdfLocation;
    }

    /**
     * 승인/거부 요청
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ApprovalRequest {
        /**
         * APPROVE or REJECT
         */
        private String action;
        
        /**
         * 승인/거부 사유
         */
        private String comment;
    }

    /**
     * 목록 조회 응답
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ListResponse {
        private List<Response> canonicalDataList;
        private Integer totalCount;
    }

    /**
     * ID 매핑 정보 조회 (섹션 ID → 필드명 → PDF 위치)
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class IdMappingResponse {
        private Long canonicalDataId;
        private Map<String, SectionMapping> mappings;
    }

    /**
     * 섹션 매핑 정보
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class SectionMapping {
        private String sectionId;
        private String fieldName;
        private String value;
        private Integer pdfPage;
        private Map<String, Object> pdfLocation;
    }

    /**
     * 섹션 필터링 요청
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class FilterRequest {
        /**
         * 태그로 필터링
         */
        private List<String> tags;
        
        /**
         * 불일치 항목만 조회
         */
        private Boolean conflictsOnly;
        
        /**
         * 필드명 패턴 (정규식)
         */
        private String fieldNamePattern;
        
        /**
         * 특정 섹션 ID 리스트
         */
        private List<String> sectionIds;
    }
}