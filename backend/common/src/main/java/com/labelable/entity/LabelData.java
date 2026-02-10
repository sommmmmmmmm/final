package com.labelable.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "label_data")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LabelData {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 섹션 고유 ID (예: sec_001, sec_002)
     */
    @Column(name = "section_id", length = 50)
    private String sectionId;

    @Column(name = "field_name", nullable = false)
    private String fieldName;

    @Column(name = "original_value", nullable = false, columnDefinition = "TEXT")
    private String originalValue;

    @Column(name = "translated_value", columnDefinition = "TEXT")
    private String translatedValue;

    /**
     * 데이터 출처 정보 (JSON 형식)
     * 예: ["file.docx:paragraph_1", "file.xlsx:sheet_1"]
     */
    @Column(name = "provenance", columnDefinition = "TEXT")
    private String provenance;

    @Column(name = "category", nullable = false)
    private String category;

    /**
     * 태그 정보 (쉼표로 구분)
     * 예: "일반 정보,품질 정보"
     */
    @Column(name = "tags", length = 500)
    private String tags;

    /**
     * 불일치 여부
     */
    @Column(name = "has_conflict")
    @Builder.Default
    private Boolean hasConflict = false;

    /**
     * PDF 페이지 번호
     */
    @Column(name = "pdf_page")
    private Integer pdfPage;

    /**
     * PDF 내 위치 정보 (JSON 형식)
     */
    @Column(name = "pdf_location", columnDefinition = "JSON")
    private String pdfLocation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;
}