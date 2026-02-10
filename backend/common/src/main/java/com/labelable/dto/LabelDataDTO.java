package com.labelable.dto;

import lombok.*;

import java.util.List;
import java.util.Map;

public class LabelDataDTO {

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Long id;
        private String sectionId;           // 섹션 고유 ID (sec_001)
        private String fieldName;
        private String originalValue;
        private String translatedValue;
        private String category;
        private String provenance;          // JSON 문자열
        private String tags;
        private Boolean hasConflict;        // 불일치 여부
        private Integer pdfPage;            // PDF 페이지 번호
        private Map<String, Object> pdfLocation; // PDF 내 위치 정보
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateRequest {
        private Long projectId;
        private String fieldName;
        private String originalValue;
        private String translatedValue;
        private String category;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateRequest {
        private String translatedValue;
        private String category;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BatchCreateRequest {
        private Long projectId;
        private List<CreateRequest> items;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class IdMappingResponse {
        private Long projectId;
        private String projectTitle;
        private Integer totalSections;
        private List<SectionMapping> sections;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SectionMapping {
        private String sectionId;
        private String fieldName;
        private String value;
        private String category;
        private Boolean hasConflict;
        private Integer pdfPage;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SourceDataResponse {
        private Long projectId;
        private String projectTitle;
        private Map<String, Object> perSourceFields;
        private Map<String, Object> perSourceProvenance;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ListResponse {
        private Long projectId;
        private String projectTitle;
        private Integer totalCount;
        private List<Response> items;
    }
}