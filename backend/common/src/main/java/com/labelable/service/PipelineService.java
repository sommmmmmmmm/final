package com.labelable.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.labelable.dto.PipelineDTO;
import com.labelable.entity.Pipeline;
import com.labelable.entity.Project;
import com.labelable.repository.PipelineRepository;
import com.labelable.repository.ProjectRepository;
import com.labelable.service.fastapi.FastAPIService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineService {

    private final PipelineRepository pipelineRepository;
    private final ProjectRepository projectRepository;
    private final FastAPIService fastAPIService;
    private final LabelDataService labelDataService;
    private final ObjectMapper objectMapper;

    @Transactional
    public PipelineDTO.Response executePipeline(String userEmail, PipelineDTO.ExecuteRequest request) {
        // 1. 프로젝트 조회 및 권한 확인
        Project project = projectRepository.findById(request.getProjectId())
                .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다."));

        if (!project.getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        // 2. Pipeline 엔티티 생성
        Pipeline pipeline = Pipeline.builder()
                .project(project)
                .pipelineType(request.getPipelineType())
                .status("RUNNING")
                .progress(0)
                .startedAt(LocalDateTime.now())
                .build();

        // 3. 초기 단계 상태 설정
        List<PipelineDTO.StepStatus> steps = initializeSteps();
        try {
            pipeline.setStepStatuses(objectMapper.writeValueAsString(steps));
        } catch (Exception e) {
            throw new RuntimeException("단계 초기화 실패", e);
        }

        pipeline = pipelineRepository.save(pipeline);

        // 4. 비동기로 파이프라인 실행
        final Long pipelineId = pipeline.getId();
        executePipelineAsync(pipelineId, project);

        return convertToResponse(pipeline);
    }

    /**
     * 비동기 파이프라인 실행
     */
    private void executePipelineAsync(Long pipelineId, Project project) {
        new Thread(() -> {
            Pipeline pipeline = pipelineRepository.findById(pipelineId).orElse(null);
            if (pipeline == null) return;

            try {
                // Step 1: 파일 경로 준비 (10%)
                updateStep(pipeline, "데이터 추출", "RUNNING", 10);
                
                String filePathsStr = project.getFilePath();
                if (filePathsStr == null || filePathsStr.isEmpty()) {
                    throw new RuntimeException("프로젝트에 파일 경로가 없습니다.");
                }
                
                List<String> filePaths;
                if (filePathsStr.contains(",")) {
                    filePaths = Arrays.asList(filePathsStr.split(","));
                } else {
                    filePaths = Collections.singletonList(filePathsStr);
                }
                
                log.info("===== Step 1: 파일 경로 준비 =====");
                log.info("파일 개수: {}", filePaths.size());
                for (String path : filePaths) {
                    log.info("  - {}", path);
                    java.io.File file = new java.io.File(path);
                    if (!file.exists()) {
                        log.error("❌ 파일이 존재하지 않음: {}", path);
                        throw new RuntimeException("파일을 찾을 수 없습니다: " + path);
                    }
                    log.info("  ✅ 파일 확인: {} ({} bytes)", file.getName(), file.length());
                }

                // Step 2: FastAPI /extract 호출 (30%)
                updateStep(pipeline, "데이터 추출", "RUNNING", 30);
                log.info("===== Step 2: FastAPI /extract 호출 =====");
                Map<String, Object> extractResult = fastAPIService.extract(filePaths);
                log.info("Extract 응답 키: {}", extractResult.keySet());

                // ✅ Extract 결과 파싱
                Map<String, Object> perSourceFields = extractValueFromResult(extractResult, 
                    "per_source_fields", "perSourceFields");
                
                Map<String, Object> perSourceProvenance = extractValueFromResult(extractResult,
                    "field_source_provenance", "per_source_provenance", "perSourceProvenance");

                if (perSourceFields == null || perSourceFields.isEmpty()) {
                    log.error("❌ per_source_fields가 비어있거나 null입니다!");
                    throw new RuntimeException("Extract 결과에 per_source_fields가 없습니다.");
                }

                if (perSourceProvenance == null || perSourceProvenance.isEmpty()) {
                    log.error("❌ per_source_provenance가 비어있거나 null입니다!");
                    throw new RuntimeException("Extract 결과에 per_source_provenance가 없습니다.");
                }

                log.info("✅ Extract 파싱 성공:");
                log.info("- 소스 개수: {}", perSourceFields.size());
                log.info("- 소스 목록: {}", perSourceFields.keySet());

                // Step 3: FastAPI /canonical 호출 (60%) - consistency 포함!
                updateStep(pipeline, "Canonical 생성", "RUNNING", 60);
                log.info("===== Step 3: FastAPI /canonical 호출 (consistency + 병합) =====");
                Map<String, Object> canonicalResult = fastAPIService.createCanonical(
                        perSourceFields, perSourceProvenance
                );
                log.info("✅ Canonical 생성 완료");
                log.info("Canonical 응답 키: {}", canonicalResult.keySet());

                // ✅ Canonical 응답에는 mapping, consistency, canonical, field_tags, pdf_report 포함
                Map<String, Object> canonical = (Map<String, Object>) canonicalResult.get("canonical");
                Map<String, Object> consistency = (Map<String, Object>) canonicalResult.get("consistency");
                Map<String, Object> mapping = (Map<String, Object>) canonicalResult.get("mapping");
                
                if (canonical == null) {
                    throw new RuntimeException("Canonical 데이터가 없습니다.");
                }

                // ✅ consistency와 canonical을 각각 저장
                pipeline.setSchemaResult(objectMapper.writeValueAsString(consistency));
                pipeline.setTranslationResult(objectMapper.writeValueAsString(canonicalResult));

                // ✅ PDF URL 확인
                String pdfUrl = (String) canonicalResult.get("pdf_url");
                String pdfReport = (String) canonicalResult.get("pdf_report");
                if (pdfUrl != null) {
                    log.info("✅ S3 PDF URL: {}", pdfUrl);
                } else if (pdfReport != null) {
                    log.info("⚠️ 로컬 PDF 경로: {}", pdfReport);
                }

                // Step 4: LabelData 저장 (85%)
                updateStep(pipeline, "데이터 저장", "RUNNING", 85);
                log.info("===== Step 4: LabelData 저장 =====");
                labelDataService.saveCanonicalData(project.getId(), canonicalResult);
                log.info("✅ LabelData 저장 완료");

                // Step 5: 최종 리포트 생성 (95%)
                updateStep(pipeline, "리포트 생성", "RUNNING", 95);
                log.info("===== Step 5: 최종 리포트 생성 =====");
                Map<String, Object> finalReport = generateFinalReport(
                        extractResult,
                        consistency,
                        canonicalResult
                );
                pipeline.setFinalReportResult(objectMapper.writeValueAsString(finalReport));
                log.info("✅ 최종 리포트 생성 완료");

                // Step 6: 완료 (100%)
                pipeline.setStatus("COMPLETED");
                pipeline.setProgress(100);
                pipeline.setCompletedAt(LocalDateTime.now());
                updateAllStepsCompleted(pipeline);

                pipelineRepository.save(pipeline);
                log.info("===== 파이프라인 실행 완료: pipelineId={} =====", pipelineId);

            } catch (Exception e) {
                log.error("===== 파이프라인 실행 실패: pipelineId={} =====", pipelineId, e);
                log.error("에러 타입: {}", e.getClass().getName());
                log.error("에러 메시지: {}", e.getMessage());
                if (e.getCause() != null) {
                    log.error("원인: {}", e.getCause().getMessage());
                }

                String detailedError = e.getMessage();
                if (e.getCause() != null) {
                    detailedError += " (원인: " + e.getCause().getMessage() + ")";
                }

                if (detailedError != null && detailedError.length() > 1000) {
                    detailedError = detailedError.substring(0, 1000) + "... (메시지가 잘렸습니다)";
                }

                pipeline.setStatus("FAILED");
                pipeline.setProgress(100);
                pipeline.setCompletedAt(LocalDateTime.now());
                pipeline.setErrorMessage(detailedError);
                updateAllStepsFailed(pipeline, detailedError);
                pipelineRepository.save(pipeline);
            }
        }).start();
    }

    /**
     * Extract 결과에서 값 추출 (여러 키 형식 지원)
     */
    private Map<String, Object> extractValueFromResult(Map<String, Object> result, String... possibleKeys) {
        for (String key : possibleKeys) {
            Object value = result.get(key);
            if (value instanceof Map) {
                return (Map<String, Object>) value;
            }
        }
        return null;
    }

    /**
     * 최종 리포트 생성
     */
    private Map<String, Object> generateFinalReport(
            Map<String, Object> extractResult,
            Map<String, Object> consistencyResult,
            Map<String, Object> canonicalResult) {

        Map<String, Object> report = new HashMap<>();
        report.put("timestamp", LocalDateTime.now().toString());
        
        // Canonical 정보
        Map<String, Object> canonicalMap = (Map<String, Object>) canonicalResult.get("canonical");
        if (canonicalMap != null) {
            Map<String, Object> canonicalFields = (Map<String, Object>) canonicalMap.get("fields");
            report.put("totalFields", canonicalFields != null ? canonicalFields.size() : 0);
        }

        // 불일치 정보 (consistency는 이미 파라미터로 받음)
        if (consistencyResult != null) {
            List<Map<String, Object>> diffs = (List<Map<String, Object>>) consistencyResult.get("diffs");
            report.put("inconsistentFields", diffs != null ? diffs.size() : 0);
        }

        // 소스 개수
        Map<String, Object> perSourceFields = extractValueFromResult(extractResult,
            "per_source_fields", "perSourceFields");
        report.put("sourceCount", perSourceFields != null ? perSourceFields.size() : 0);

        // PDF 경로
        String pdfPath = (String) canonicalResult.get("pdf_report");
        if (pdfPath == null) {
            pdfPath = (String) canonicalResult.get("pdfReport");
        }
        report.put("pdfPath", pdfPath);

        // PDF URL (S3)
        String pdfUrl = (String) canonicalResult.get("pdf_url");
        if (pdfUrl == null) {
            pdfUrl = (String) canonicalResult.get("pdfUrl");
        }
        report.put("pdfUrl", pdfUrl);

        return report;
    }

    /**
     * 초기 단계 설정
     */
    private List<PipelineDTO.StepStatus> initializeSteps() {
        List<PipelineDTO.StepStatus> steps = new ArrayList<>();
        String[] stepNames = {
                "데이터 추출",      // Extract
                "Canonical 생성",   // Canonical (consistency 포함)
                "규제 필드 선정",    // Regulatory required fields
                "데이터 저장",      // LabelData 저장
                "리포트 생성",      // 최종 리포트
                "완료"
        };

        for (String stepName : stepNames) {
            steps.add(PipelineDTO.StepStatus.builder()
                    .stepName(stepName)
                    .status("PENDING")
                    .progress(0)
                    .build());
        }

        return steps;
    }

    @Transactional(readOnly = true)
    public PipelineDTO.Response getPipelineStatus(String userEmail, Long pipelineId) {
        Pipeline pipeline = pipelineRepository.findByIdWithProjectAndUser(pipelineId)
                .orElseThrow(() -> new RuntimeException("파이프라인을 찾을 수 없습니다."));

        if (!pipeline.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        return convertToResponse(pipeline);
    }

    @Transactional(readOnly = true)
    public PipelineDTO.ResultResponse getPipelineResult(String userEmail, Long pipelineId) {
        Pipeline pipeline = pipelineRepository.findByIdWithProjectAndUser(pipelineId)
                .orElseThrow(() -> new RuntimeException("파이프라인을 찾을 수 없습니다."));

        if (!pipeline.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        if (!"COMPLETED".equals(pipeline.getStatus())) {
            throw new RuntimeException("완료된 파이프라인만 결과 조회가 가능합니다.");
        }

        return PipelineDTO.ResultResponse.builder()
                .pipelineId(pipeline.getId())
                .schemaResult(parseJson(pipeline.getSchemaResult()))
                .translationResult(parseJson(pipeline.getTranslationResult()))
                .diagnosisResult(parseJson(pipeline.getDiagnosisResult()))
                .checklistResult(parseJson(pipeline.getChecklistResult()))
                .finalReportResult(parseJson(pipeline.getFinalReportResult()))
                .build();
    }

    @Transactional
    public void stopPipeline(String userEmail, Long pipelineId) {
        Pipeline pipeline = pipelineRepository.findByIdWithProjectAndUser(pipelineId)
                .orElseThrow(() -> new RuntimeException("파이프라인을 찾을 수 없습니다."));

        if (!pipeline.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        if (!"RUNNING".equals(pipeline.getStatus())) {
            throw new RuntimeException("실행 중인 파이프라인만 중단할 수 있습니다.");
        }

        pipeline.setStatus("STOPPED");
        pipeline.setCompletedAt(LocalDateTime.now());
        pipelineRepository.save(pipeline);
    }

    @Transactional
    public PipelineDTO.Response reExecutePipeline(String userEmail, Long pipelineId) {
        Pipeline oldPipeline = pipelineRepository.findByIdWithProjectAndUser(pipelineId)
                .orElseThrow(() -> new RuntimeException("파이프라인을 찾을 수 없습니다."));

        if (!oldPipeline.getProject().getUser().getEmail().equals(userEmail)) {
            throw new RuntimeException("권한이 없습니다.");
        }

        PipelineDTO.ExecuteRequest request = PipelineDTO.ExecuteRequest.builder()
                .projectId(oldPipeline.getProject().getId())
                .pipelineType(oldPipeline.getPipelineType())
                .build();

        return executePipeline(userEmail, request);
    }

    private void updateStep(Pipeline pipeline, String stepName, String status, int progress) {
        try {
            List<PipelineDTO.StepStatus> steps = objectMapper.readValue(
                    pipeline.getStepStatuses(),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, PipelineDTO.StepStatus.class));

            for (PipelineDTO.StepStatus step : steps) {
                if (step.getStepName().equals(stepName)) {
                    step.setStatus(status);
                    step.setProgress(progress);
                    break;
                }
            }

            pipeline.setStepStatuses(objectMapper.writeValueAsString(steps));
            pipeline.setProgress(progress);
            pipelineRepository.save(pipeline);

        } catch (Exception e) {
            log.error("단계 업데이트 실패", e);
        }
    }

    private void updateAllStepsCompleted(Pipeline pipeline) {
        try {
            List<PipelineDTO.StepStatus> steps = objectMapper.readValue(
                    pipeline.getStepStatuses(),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, PipelineDTO.StepStatus.class));

            for (PipelineDTO.StepStatus step : steps) {
                step.setStatus("COMPLETED");
                step.setProgress(100);
            }

            pipeline.setStepStatuses(objectMapper.writeValueAsString(steps));

        } catch (Exception e) {
            log.error("단계 완료 처리 실패", e);
        }
    }

    private void updateAllStepsFailed(Pipeline pipeline, String errorMessage) {
        try {
            List<PipelineDTO.StepStatus> steps = objectMapper.readValue(
                    pipeline.getStepStatuses(),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, PipelineDTO.StepStatus.class));

            for (PipelineDTO.StepStatus step : steps) {
                if ("RUNNING".equals(step.getStatus()) || "PENDING".equals(step.getStatus())) {
                    step.setStatus("FAILED");
                    step.setMessage(errorMessage);
                }
            }

            pipeline.setStepStatuses(objectMapper.writeValueAsString(steps));

        } catch (Exception e) {
            log.error("단계 실패 처리 실패", e);
        }
    }

    private PipelineDTO.Response convertToResponse(Pipeline pipeline) {
        List<PipelineDTO.StepStatus> steps = new ArrayList<>();
        try {
            if (pipeline.getStepStatuses() != null) {
                steps = objectMapper.readValue(
                        pipeline.getStepStatuses(),
                        objectMapper.getTypeFactory().constructCollectionType(List.class,
                                PipelineDTO.StepStatus.class));
            }
        } catch (Exception e) {
            log.error("단계 상태 파싱 실패", e);
        }

        return PipelineDTO.Response.builder()
                .id(pipeline.getId())
                .projectId(pipeline.getProject().getId())
                .pipelineType(pipeline.getPipelineType())
                .status(pipeline.getStatus())
                .progress(pipeline.getProgress())
                .steps(steps)
                .startedAt(pipeline.getStartedAt())
                .completedAt(pipeline.getCompletedAt())
                .build();
    }

    private Map<String, Object> parseJson(String json) {
        try {
            if (json == null || json.isEmpty()) {
                return new HashMap<>();
            }
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.error("JSON 파싱 실패", e);
            return new HashMap<>();
        }
    }
}
