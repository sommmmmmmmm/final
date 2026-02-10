package com.labelable.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.labelable.dto.ReportDTO;
import com.labelable.entity.Pipeline;
import com.labelable.entity.Report;
import com.labelable.entity.Project;
import com.labelable.repository.PipelineRepository;
import com.labelable.repository.ReportRepository;
import com.labelable.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final ReportRepository reportRepository;
    private final ProjectRepository projectRepository;
    private final PipelineRepository pipelineRepository;
    private final ObjectMapper objectMapper;

    /**
     * 보고서 생성 - Pipeline 결과 기반
     * FastAPI는 이미 Pipeline에서 호출되었음!
     */
    @Transactional
    public ReportDTO.Response createReport(String userEmail, ReportDTO.CreateRequest request) {
        // 1. 프로젝트 조회 및 권한 확인
        Project project = projectRepository.findById(request.getProjectId())
                .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다."));

        if (!project.getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        // 2. Pipeline 결과 확인 (선택사항)
        Pipeline pipeline = null;
        if (request.getPipelineId() != null) {
            pipeline = pipelineRepository.findById(request.getPipelineId())
                    .orElseThrow(() -> new RuntimeException("파이프라인을 찾을 수 없습니다."));

            if (!"COMPLETED".equals(pipeline.getStatus())) {
                throw new RuntimeException("완료된 파이프라인만 보고서로 생성할 수 있습니다.");
            }
        }

        // 3. Report 엔티티 생성
        Report report = Report.builder()
                .project(project)
                .reportType(request.getReportType())
                .status("PROCESSING")
                .progress(0)
                .build();

        report = reportRepository.save(report);

        // 4. Pipeline 결과를 Report로 변환 (비동기)
        final Long reportId = report.getId();
        final Long pipelineId = pipeline != null ? pipeline.getId() : null;
        
        generateReportFromPipeline(reportId, pipelineId);

        return convertToResponse(report);
    }

    /**
     * Pipeline 결과를 기반으로 보고서 생성
     */
    private void generateReportFromPipeline(Long reportId, Long pipelineId) {
        new Thread(() -> {
            try {
                Report report = reportRepository.findById(reportId).orElse(null);
                if (report == null) return;

                // Pipeline 결과 로드
                Pipeline pipeline = pipelineId != null 
                    ? pipelineRepository.findById(pipelineId).orElse(null) 
                    : null;

                if (pipeline == null) {
                    // Pipeline 없이 생성하는 경우
                    report.setStatus("COMPLETED");
                    report.setProgress(100);
                    report.setContent("파이프라인 결과 없이 생성된 보고서");
                    reportRepository.save(report);
                    return;
                }

                // Pipeline의 최종 결과를 Report에 복사
                report.setProgress(50);
                report.setCurrentStep("보고서 데이터 변환 중");
                reportRepository.save(report);

                // Canonical 결과를 보고서 내용으로 설정
                if (pipeline.getTranslationResult() != null) {
                    Map<String, Object> translationResult = objectMapper.readValue(
                        pipeline.getTranslationResult(), 
                        Map.class
                    );
                    
                    Map<String, Object> canonical = (Map<String, Object>) 
                        translationResult.get("canonical");
                    
                    if (canonical != null) {
                        report.setContent(objectMapper.writeValueAsString(canonical));
                    }
                }

                // 정합성 이슈를 태그로 저장
                if (pipeline.getDiagnosisResult() != null) {
                    report.setTagsJson(pipeline.getDiagnosisResult());
                }

                // 최종 리포트 결과 저장
                if (pipeline.getFinalReportResult() != null) {
                    report.setErrorMessage("상세 정보: " + pipeline.getFinalReportResult());
                }

                report.setStatus("COMPLETED");
                report.setProgress(100);
                report.setCurrentStep("보고서 생성 완료");
                reportRepository.save(report);

                log.info("보고서 생성 완료: reportId={}", reportId);

            } catch (Exception e) {
                log.error("보고서 생성 실패: reportId={}", reportId, e);
                Report report = reportRepository.findById(reportId).orElse(null);
                if (report != null) {
                    report.setStatus("FAILED");
                    report.setProgress(100);
                    report.setErrorMessage("보고서 생성 실패: " + e.getMessage());
                    reportRepository.save(report);
                }
            }
        }).start();
    }

    @Transactional(readOnly = true)
    public ReportDTO.StatusResponse getReportStatus(Long reportId, String userEmail) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new RuntimeException("보고서를 찾을 수 없습니다."));

        if (!report.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        return ReportDTO.StatusResponse.builder()
                .reportId(report.getId())
                .status(report.getStatus())
                .progress(report.getProgress())
                .currentStep(report.getCurrentStep())
                .build();
    }

    @Transactional(readOnly = true)
    public ReportDTO.Response getReport(Long reportId, String userEmail) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new RuntimeException("보고서를 찾을 수 없습니다."));

        if (!report.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        return convertToResponse(report);
    }

    @Transactional(readOnly = true)
    public ReportDTO.ListResponse getUserReports(String userEmail, String reportType) {
        List<Report> reports;

        if (reportType != null && !reportType.isEmpty()) {
            reports = reportRepository.findByProjectUserEmailAndReportTypeOrderByCreatedAtDesc(
                    userEmail, reportType);
        } else {
            reports = reportRepository.findByProjectUserEmailOrderByCreatedAtDesc(userEmail);
        }

        List<ReportDTO.Response> reportList = reports.stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());

        return ReportDTO.ListResponse.builder()
                .reports(reportList)
                .total((int) reportList.size())
                .build();
    }

    /**
     * 보고서 PDF 다운로드
     */
    @Transactional(readOnly = true)
    public Resource downloadReport(Long reportId, String userEmail, String format) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new RuntimeException("보고서를 찾을 수 없습니다."));

        if (!report.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("보고서에 접근할 권한이 없습니다.");
        }

        if (!"COMPLETED".equals(report.getStatus())) {
            throw new RuntimeException("완료된 보고서만 다운로드할 수 있습니다.");
        }

        try {
            byte[] fileBytes;

            if ("EXCEL".equalsIgnoreCase(format)) {
                fileBytes = generateExcelReport(report);
            } else {
                fileBytes = generatePdfReport(report);
            }

            return new ByteArrayResource(fileBytes);

        } catch (Exception e) {
            throw new RuntimeException("파일 생성 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    /**
     * PDF 보고서 생성
     */
    private byte[] generatePdfReport(Report report) throws Exception {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        StringBuilder content = new StringBuilder();
        content.append("=".repeat(60)).append("\n");
        content.append("라벨링 보고서\n");
        content.append("=".repeat(60)).append("\n\n");

        content.append("보고서 ID: ").append(report.getId()).append("\n");
        content.append("프로젝트 ID: ").append(report.getProject().getId()).append("\n");
        content.append("프로젝트명: ").append(report.getProject().getTitle()).append("\n");
        content.append("보고서 유형: ").append(report.getReportType()).append("\n");
        content.append("상태: ").append(report.getStatus()).append("\n");
        content.append("생성일시: ").append(
                report.getCreatedAt() != null ? report.getCreatedAt().format(formatter) : "N/A").append("\n\n");

        content.append("-".repeat(60)).append("\n");
        content.append("보고서 내용\n");
        content.append("-".repeat(60)).append("\n\n");

        if (report.getContent() != null && !report.getContent().isEmpty()) {
            try {
                // JSON을 읽기 쉬운 형태로 변환
                Map<String, Object> contentMap = objectMapper.readValue(report.getContent(), Map.class);
                for (Map.Entry<String, Object> entry : contentMap.entrySet()) {
                    content.append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
                }
            } catch (Exception e) {
                content.append(report.getContent());
            }
        } else {
            content.append("내용 없음\n");
        }

        content.append("\n").append("=".repeat(60)).append("\n");
        content.append("보고서 끝\n");
        content.append("=".repeat(60)).append("\n");

        return content.toString().getBytes("UTF-8");
    }

    /**
     * Excel 보고서 생성
     */
    private byte[] generateExcelReport(Report report) throws Exception {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        StringBuilder csv = new StringBuilder();
        csv.append("항목,내용\n");
        csv.append("보고서 ID,").append(report.getId()).append("\n");
        csv.append("프로젝트 ID,").append(report.getProject().getId()).append("\n");
        csv.append("프로젝트명,").append(report.getProject().getTitle()).append("\n");
        csv.append("보고서 유형,").append(report.getReportType()).append("\n");
        csv.append("상태,").append(report.getStatus()).append("\n");

        if (report.getContent() != null) {
            csv.append("내용,\"").append(report.getContent().replace("\"", "\"\"")).append("\"\n");
        }

        return csv.toString().getBytes("UTF-8");
    }

    @Transactional
    public void deleteReport(Long reportId, String userEmail) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new RuntimeException("보고서를 찾을 수 없습니다."));

        if (!report.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        reportRepository.delete(report);
    }

    private ReportDTO.Response convertToResponse(Report report) {
        return ReportDTO.Response.builder()
                .id(report.getId())
                .projectId(report.getProject().getId())
                .reportType(report.getReportType())
                .status(report.getStatus())
                .progress(report.getProgress())
                .currentStep(report.getCurrentStep())
                .content(report.getContent())
                .tagsJson(report.getTagsJson())
                .errorMessage(report.getErrorMessage())
                .createdAt(report.getCreatedAt())
                .updatedAt(report.getUpdatedAt())
                .build();
    }
}