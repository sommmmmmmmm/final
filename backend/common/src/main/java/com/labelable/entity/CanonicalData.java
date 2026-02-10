package com.labelable.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Canonical 병합 데이터 저장 엔티티
 * FastAPI /canonical 응답 결과를 저장
 */
@Entity
@Table(name = "canonical_data")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CanonicalData {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pipeline_id")
    private Pipeline pipeline;

    /**
     * FastAPI canonical.fields (병합된 최종 필드들)
     * JSON 형식으로 저장: { "제품명": "레몬탄산음료", "배치번호": "L250101A" }
     */
    @Column(name = "canonical_fields", columnDefinition = "MEDIUMTEXT")
    private String canonicalFields;

    /**
     * FastAPI canonical.provenance (각 필드의 출처)
     * JSON 형식: { "제품명": ["file.docx:paragraph_1"], "배치번호": ["file.xlsx:sheet_1"] }
     */
    @Column(name = "provenance", columnDefinition = "MEDIUMTEXT")
    private String provenance;

    /**
     * FastAPI consistency.diffs (불일치 정보)
     * JSON 형식: [{ "field": "제품명", "values": {...}, "suggested_value": "..." }]
     */
    @Column(name = "consistency_diffs", columnDefinition = "MEDIUMTEXT")
    private String consistencyDiffs;

    /**
     * FastAPI field_tags (필드 태그/카테고리)
     * JSON 형식: { "제품명": ["일반 정보"], "배치번호": ["품질 정보"] }
     */
    @Column(name = "field_tags", columnDefinition = "TEXT")
    private String fieldTags;

    /**
     * ID가 부여된 섹션 JSON
     * 내부 처리용: [{ "sectionId": "sec_001", "fieldName": "제품명", ... }]
     */
    @Column(name = "sections_json", columnDefinition = "MEDIUMTEXT")
    private String sectionsJson;

    /**
     * S3에 저장된 JSON 파일 경로 (섹션 ID 포함)
     */
    @Column(name = "json_s3_path", length = 500)
    private String jsonS3Path;

    /**
     * FastAPI pdf_report 경로 (S3 URI)
     * 예: s3://bucket-name/outputs/temp/report_20251209.pdf
     */
    @Column(name = "pdf_s3_path", length = 500)
    private String pdfS3Path;

    /**
     * 통계: 총 필드 개수
     */
    @Column(name = "total_fields")
    private Integer totalFields;

    /**
     * 통계: 불일치 필드 개수
     */
    @Column(name = "inconsistent_fields")
    private Integer inconsistentFields;

    /**
     * 통계: 원본 소스 개수
     */
    @Column(name = "source_count")
    private Integer sourceCount;

    /**
     * 승인 상태: PENDING, APPROVED, REJECTED
     */
    @Column(name = "approval_status", length = 20)
    @Builder.Default
    private String approvalStatus = "PENDING";

    /**
     * 승인 일시
     */
    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    /**
     * 승인자 이메일
     */
    @Column(name = "approved_by", length = 255)
    private String approvedBy;

    /**
     * 승인/거부 사유
     */
    @Column(name = "approval_comment", columnDefinition = "TEXT")
    private String approvalComment;

    /**
     * 버전 (재생성 시 증가)
     */
    @Column(name = "version")
    @Builder.Default
    private Integer version = 1;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}