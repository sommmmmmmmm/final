package com.labelable.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "pipelines")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Pipeline {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project; // ← 추가

    @Column(name = "pipeline_type")
    private String pipelineType; // ← 추가 (예: "ANALYSIS", "VALIDATION")

    @Column(name = "label_job_id")
    private String labelJobId;

    @Column(name = "status", nullable = false)
    private String status; // "RUNNING", "COMPLETED", "FAILED", "STOPPED"

    @Column(name = "progress")
    private Integer progress; // 0-100

    @Column(name = "step_statuses", columnDefinition = "TEXT")
    private String stepStatuses; // JSON 형태로 저장

    @Column(name = "schema_result", columnDefinition = "MEDIUMTEXT")
    private String schemaResult;

    @Column(name = "translation_result", columnDefinition = "MEDIUMTEXT")
    private String translationResult;

    @Column(name = "diagnosis_result", columnDefinition = "MEDIUMTEXT")
    private String diagnosisResult;

    @Column(name = "checklist_result", columnDefinition = "MEDIUMTEXT")
    private String checklistResult;

    @Column(name = "final_report_result", columnDefinition = "MEDIUMTEXT")
    private String finalReportResult;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
