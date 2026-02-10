package com.labelable.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "projects")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Project {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(nullable = false, length = 255)
    private String country;

    @Column(nullable = false, length = 255)
    @Builder.Default
    private String status = "PROCESSING";

    @Column(name = "file_type", length = 20)
    private String fileType;

    @Column(name = "original_file_name", length = 500)
    private String originalFileName;

    @Column(name = "file_path", length = 1000)
    private String filePath;

    /**
     * S3에 저장된 Canonical JSON 경로
     */
    @Column(name = "canonical_json_path", length = 500)
    private String canonicalJsonPath;

    /**
     * S3에 저장된 Canonical PDF 경로
     */
    @Column(name = "canonical_pdf_path", length = 500)
    private String canonicalPdfPath;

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

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
    
    @Column(name = "merge_pdf_path", length = 500)
    private String mergePdfPath; // 정합 보고서 PDF S3 경로

    @Column(name = "final_pdf_path", length = 500)
    private String finalPdfPath; // 최종 보고서 PDF S3 경로
}
