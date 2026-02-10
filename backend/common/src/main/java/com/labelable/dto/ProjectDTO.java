package com.labelable.dto;

import lombok.*;
import java.time.LocalDateTime;
import java.util.List;

public class ProjectDTO {

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class CreateRequest {
        private String title;
        private String country;
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Response {
        private Long id;
        private String title;
        private String country;
        private String status;
        private String fileType;
        private String originalFileName;
        private String filePath;
        private LocalDateTime createdAt;
        private Long userId;
        
        // ✅ PDF 경로 필드 추가
        private String mergePdfPath;  // 정합 보고서 PDF S3 경로
        private String finalPdfPath;  // 최종 보고서 PDF S3 경로
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ListResponse {
        private List<Response> projects;
        private int totalCount;
    }
}