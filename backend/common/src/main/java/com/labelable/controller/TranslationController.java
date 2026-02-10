package com.labelable.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.labelable.dto.ApiResponse;
import com.labelable.entity.Pipeline;
import com.labelable.entity.Project;
import com.labelable.repository.PipelineRepository;
import com.labelable.repository.ProjectRepository;
import com.labelable.service.S3Service;
import com.labelable.service.fastapi.FastAPIReportService;
import com.labelable.service.fastapi.FastAPIService;
import org.springframework.beans.factory.annotation.Value;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Tag(name = "번역 & 규제 진단 API", description = "식품 라벨 번역 및 규제 진단 파이프라인")
@RestController
@RequestMapping("/api/translation")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class TranslationController {

    private final ProjectRepository projectRepository;
    private final PipelineRepository pipelineRepository;
    private final FastAPIService fastAPIService;
    private final S3Service s3Service;
    private final FastAPIReportService fastAPIReportService;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    @Value("${fastapi.diagnosis-url:${fastapi.base-url}}")
    private String diagnosisApiBase;
    
    @Operation(summary = "프로젝트 번역 & 진단 시작", 
               description = "프로젝트의 파일을 Extract → Canonical → 번역 & 진단 파이프라인 실행")
    @PostMapping("/projects/{projectId}/start")
    public ResponseEntity<ApiResponse<Map<String, Object>>> startTranslation(
            @Parameter(description = "프로젝트 ID") @PathVariable Long projectId,
            @Parameter(description = "대상 국가 (US, EU, JP, CN 등)") @RequestParam String targetCountry,
            Authentication authentication) {
        
        Pipeline pipeline = null;
        
        try {
            log.info("=== 번역 & 진단 시작: projectId={}, targetCountry={} ===", projectId, targetCountry);

            // 1. 프로젝트 조회
            Project project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다: " + projectId));

            log.info("프로젝트 조회 성공: {}", project.getTitle());

            if (project.getFilePath() == null || project.getFilePath().isEmpty()) {
                throw new RuntimeException("프로젝트에 업로드된 파일이 없습니다.");
            }

            // 2. Pipeline 생성
            pipeline = Pipeline.builder()
                    .project(project)
                    .pipelineType("TRANSLATION")
                    .status("RUNNING")
                    .progress(0)
                    .startedAt(LocalDateTime.now())
                    .createdAt(LocalDateTime.now())
                    .build();
            pipelineRepository.save(pipeline);

            // 3. 기존 ANALYSIS 파이프라인의 canonical 결과 사용 (extract/canonical 재실행 없음)
            log.info("Step 1: ANALYSIS 파이프라인 결과 로드 중...");
            pipeline.setProgress(20);
            pipelineRepository.save(pipeline);

            Pipeline analysisPipeline = pipelineRepository
                    .findTopByProjectIdAndPipelineTypeAndStatusOrderByCreatedAtDesc(projectId, "ANALYSIS", "COMPLETED")
                    .orElseThrow(() -> new RuntimeException("ANALYSIS 파이프라인이 완료된 적이 없습니다. 먼저 분석을 완료하세요."));

            pipelineRepository.findTopByProjectIdAndPipelineTypeOrderByCreatedAtDesc(projectId, "ANALYSIS")
                    .filter(latest -> !Objects.equals(latest.getId(), analysisPipeline.getId()))
                    .ifPresent(latest -> log.warn("최근 ANALYSIS 상태가 {} 이므로 직전 COMPLETED 파이프라인(id={})을 사용합니다.", latest.getStatus(), analysisPipeline.getId()));

            Map<String, Object> canonicalResult = null;
            if (analysisPipeline.getTranslationResult() != null) {
                canonicalResult = objectMapper.readValue(
                        analysisPipeline.getTranslationResult(),
                        Map.class
                );
            }

            if (canonicalResult == null) {
                throw new RuntimeException("ANALYSIS 파이프라인 canonical 결과를 찾을 수 없습니다.");
            }

            Map<String, Object> canonical = (Map<String, Object>) canonicalResult.get("canonical");
            if (canonical == null && canonicalResult.get("fields") instanceof Map) {
                canonical = canonicalResult;
            }

            if (canonical == null || canonical.get("fields") == null) {
                log.error("❌ Canonical 데이터가 없습니다 (ANALYSIS 결과)");
                throw new RuntimeException("Canonical 데이터가 없습니다.");
            }

            log.info("✅ Canonical 로드 완료 (기존 ANALYSIS 결과)");

            // 4. 규제 필드 선정 (/regulatory-fields)
            log.info("Step 2: 규제 필드 선정 중...");
            pipeline.setProgress(40);
            pipelineRepository.save(pipeline);

            Map<String, Object> regulatoryResult = fastAPIService.fetchRegulatoryFields(
                    targetCountry,
                    canonicalResult
            );

            if (regulatoryResult != null) {
                pipeline.setChecklistResult(objectMapper.writeValueAsString(regulatoryResult));
                log.info("✅ 규제 필드 선정 완료: required_fields={}",
                        regulatoryResult.get("required_fields") != null
                                ? ((List<?>) regulatoryResult.get("required_fields")).size()
                                : 0);
            } else {
                log.warn("⚠️ 규제 필드 결과가 비어있습니다.");
            }

            // 5. ✅ Label Job 생성 (번역 & 진단)
            log.info("Step 3: Label Job 생성 및 RAG API 호출 중...");
            pipeline.setProgress(60);
            pipelineRepository.save(pipeline);

            Map<String, Object> canonicalForJob = buildCanonicalForLabelJob(
                    regulatoryResult,
                    canonical
            );
            // 원본 데이터 패널에는 규제 필드로 축약된 canonical을 노출
            pipeline.setSchemaResult(objectMapper.writeValueAsString(canonicalForJob));

            Map<String, Object> diagnosisRequest = new HashMap<>();
            diagnosisRequest.put("canonical", canonicalForJob);
            diagnosisRequest.put("base_language", "ko");
            diagnosisRequest.put("target_language", "en");

            String diagnosisUrl = diagnosisApiBase + "/api/v1/label-jobs?target_country=" + targetCountry;
            
            log.info("▶ RAG API 호출: {}", diagnosisUrl);
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(diagnosisRequest, headers);

            ResponseEntity<Map> diagnosisResponse = restTemplate.postForEntity(diagnosisUrl, entity, Map.class);
            Map<String, Object> ragApiResponse = diagnosisResponse.getBody();

            if (ragApiResponse == null) {
                throw new RuntimeException("RAG API 응답이 없습니다.");
            }

            log.info("✅ RAG API 응답 성공");
            log.info("📊 응답 keys: {}", ragApiResponse.keySet());

            String jobId = ragApiResponse.get("job_id") != null
                    ? ragApiResponse.get("job_id").toString()
                    : ragApiResponse.get("jobId") != null
                        ? ragApiResponse.get("jobId").toString()
                        : null;

            if (jobId != null) {
                pipeline.setLabelJobId(jobId);
                log.info("📌 LabelJob ID: {}", jobId);
            } else {
                log.warn("⚠️ LabelJob ID를 찾을 수 없습니다 (응답 keys: {})", ragApiResponse.keySet());
            }

            // 7. ✅ 생성된 LabelJob을 통해 번역/진단 재조회 (스펙 순서 준수)
            if (jobId == null || jobId.isEmpty()) {
                throw new RuntimeException("LabelJob ID를 찾을 수 없습니다.");
            }

            Map<String, Object> translation = fastAPIReportService.getTranslation(jobId);
            Map<String, Object> diagnosis = fastAPIReportService.getDiagnosis(jobId);

            if (translation == null) {
                translation = (Map<String, Object>) ragApiResponse.get("translation");
            }
            if (diagnosis == null) {
                diagnosis = (Map<String, Object>) ragApiResponse.get("diagnosis");
            }

            if (translation == null || diagnosis == null) {
                log.error("❌ LabelJob 번역/진단 조회 실패");
                log.error("📊 label job id: {}", jobId);
                throw new RuntimeException("LabelJob에서 번역/진단을 조회할 수 없습니다.");
            }

            Map<String, Object> translationForFrontend = buildTranslationForFrontend(translation, targetCountry, jobId);
            Map<String, Object> diagnosisForFrontend = buildDiagnosisForFrontend(
                    diagnosis,
                    jobId,
                    regulatoryResult
            );

            log.info("📦 Translation fields 개수: {}", 
                    ((Map<?, ?>) translationForFrontend.getOrDefault("fields", Collections.emptyMap())).size());
            log.info("📊 Diagnosis results 개수: {}", ((List<?>) diagnosisForFrontend.getOrDefault("results", Collections.emptyList())).size());
            log.info("📊 Summary: {}", diagnosisForFrontend.get("summary"));

            // 7. DB 저장
            String translationJson = objectMapper.writeValueAsString(translationForFrontend);
            String diagnosisJson = objectMapper.writeValueAsString(diagnosisForFrontend);
            
            pipeline.setTranslationResult(translationJson);
            pipeline.setDiagnosisResult(diagnosisJson);
            pipeline.setProgress(100);
            pipeline.setStatus("COMPLETED");
            pipeline.setCompletedAt(LocalDateTime.now());
            pipelineRepository.save(pipeline);

            log.info("✅ 번역 & 진단 완료: pipeline_id={}", pipeline.getId());

            // 8. 응답 구성
            Map<String, Object> response = new HashMap<>();
            response.put("projectId", projectId);
            response.put("pipelineId", pipeline.getId());
            response.put("targetCountry", targetCountry);
            response.put("labelJobId", pipeline.getLabelJobId());
            response.put("status", "COMPLETED");
            response.put("progress", 100);
            response.put("completedAt", pipeline.getCompletedAt());

            return ResponseEntity.ok(ApiResponse.success("번역 & 진단 완료", response));

        } catch (Exception e) {
            log.error("❌ 번역 & 진단 실패: projectId={}", projectId, e);
            
            if (pipeline != null) {
                pipeline.setStatus("FAILED");
                String errorMsg = e.getMessage();
                if (errorMsg != null && errorMsg.length() > 500) {
                    errorMsg = errorMsg.substring(0, 500) + "...";
                }
                pipeline.setErrorMessage(errorMsg);
                pipeline.setCompletedAt(LocalDateTime.now());
                try {
                    pipelineRepository.save(pipeline);
                } catch (Exception saveEx) {
                    log.error("❌ Pipeline 저장 실패:", saveEx);
                }
            }
            
            return ResponseEntity.status(500).body(
                ApiResponse.error("번역 & 진단 실패: " + e.getMessage())
            );
        }
    }

    @Operation(summary = "번역 결과 조회")
    @GetMapping("/projects/{projectId}/translation")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTranslation(
            @Parameter(description = "프로젝트 ID") @PathVariable Long projectId,
            Authentication authentication) {
        try {
            log.info("=== 번역 결과 조회: projectId={} ===", projectId);

            Pipeline pipeline = pipelineRepository
                    .findTopByProjectIdAndPipelineTypeOrderByCreatedAtDesc(projectId, "TRANSLATION")
                    .orElseThrow(() -> new RuntimeException("번역 결과를 찾을 수 없습니다: " + projectId));

            Map<String, Object> translationData = null;
            if (pipeline.getTranslationResult() != null) {
                translationData = objectMapper.readValue(
                        pipeline.getTranslationResult(), 
                        Map.class
                );
            }

        if (isTranslationEmpty(translationData)) {
            log.info("⚠️ 저장된 번역 데이터가 비어 있어 FastAPI에서 재조회 시도 (jobId={})", pipeline.getLabelJobId());
            Map<String, Object> refreshed = refreshFromLabelJob(pipeline);
            if (refreshed.get("translation") != null) {
                translationData = (Map<String, Object>) refreshed.get("translation");
            }
        }

        if (isTranslationEmpty(translationData)) {
            log.info("⚠️ FastAPI LabelJob 조회 실패, canonical 기반 재실행 시도");
            Map<String, Object> rerun = rerunLabelJob(pipeline);
            if (rerun.get("translation") != null) {
                translationData = (Map<String, Object>) rerun.get("translation");
            }
        }

        if (isTranslationEmpty(translationData)) {
            throw new RuntimeException("번역이 아직 완료되지 않았습니다.");
        }

            log.info("📊 Translation 데이터 로드 완료");

            return ResponseEntity.ok(ApiResponse.success("번역 결과 조회 성공", translationData));

        } catch (Exception e) {
            log.error("❌ 번역 조회 실패: projectId={}", projectId, e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "진단 결과 조회")
    @GetMapping("/projects/{projectId}/diagnosis")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getDiagnosis(
            @Parameter(description = "프로젝트 ID") @PathVariable Long projectId,
            Authentication authentication) {
        try {
            log.info("=== 진단 결과 조회: projectId={} ===", projectId);

            Pipeline pipeline = pipelineRepository
                    .findTopByProjectIdAndPipelineTypeOrderByCreatedAtDesc(projectId, "TRANSLATION")
                    .orElseThrow(() -> new RuntimeException("진단 결과를 찾을 수 없습니다: " + projectId));

            Map<String, Object> diagnosisData = null;
            if (pipeline.getDiagnosisResult() != null) {
                diagnosisData = objectMapper.readValue(
                        pipeline.getDiagnosisResult(), 
                        Map.class
                );
            }

        if (isDiagnosisEmpty(diagnosisData)) {
            log.info("⚠️ 저장된 진단 데이터가 비어 있어 FastAPI에서 재조회 시도 (jobId={})", pipeline.getLabelJobId());
            Map<String, Object> refreshed = refreshFromLabelJob(pipeline);
            if (refreshed.get("diagnosis") != null) {
                diagnosisData = (Map<String, Object>) refreshed.get("diagnosis");
            }
        }

        if (isDiagnosisEmpty(diagnosisData)) {
            log.info("⚠️ FastAPI LabelJob 조회 실패, canonical 기반 재실행 시도");
            Map<String, Object> rerun = rerunLabelJob(pipeline);
            if (rerun.get("diagnosis") != null) {
                diagnosisData = (Map<String, Object>) rerun.get("diagnosis");
            }
        }

        if (isDiagnosisEmpty(diagnosisData)) {
            throw new RuntimeException("진단이 아직 완료되지 않았습니다.");
        }

            Map<String, Object> checklist = readChecklistResult(pipeline);
            if (checklist != null && (diagnosisData.get("checklist") == null)) {
                diagnosisData.put("checklist", checklist);
                try {
                    pipeline.setDiagnosisResult(objectMapper.writeValueAsString(diagnosisData));
                    pipelineRepository.save(pipeline);
                } catch (Exception persistEx) {
                    log.warn("⚠️ checklist 병합 후 파이프라인 저장 실패: {}", persistEx.getMessage());
                }
            }

            log.info("📊 Diagnosis 데이터 로드 완료");

            return ResponseEntity.ok(ApiResponse.success("진단 결과 조회 성공", diagnosisData));

        } catch (Exception e) {
            log.error("❌ 진단 조회 실패: projectId={}", projectId, e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "번역 & 진단 상태 조회")
    @GetMapping("/projects/{projectId}/status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTranslationStatus(
            @Parameter(description = "프로젝트 ID") @PathVariable Long projectId,
            Authentication authentication) {
        try {
            Pipeline pipeline = pipelineRepository
                    .findTopByProjectIdAndPipelineTypeOrderByCreatedAtDesc(projectId, "TRANSLATION")
                    .orElseThrow(() -> new RuntimeException("번역 작업을 찾을 수 없습니다: " + projectId));

            Map<String, Object> response = new HashMap<>();
            response.put("projectId", projectId);
            response.put("pipelineId", pipeline.getId());
            response.put("status", pipeline.getStatus());
            response.put("progress", pipeline.getProgress());
            response.put("startedAt", pipeline.getStartedAt());
            response.put("completedAt", pipeline.getCompletedAt());
            response.put("labelJobId", pipeline.getLabelJobId());
            response.put("errorMessage", pipeline.getErrorMessage());

            return ResponseEntity.ok(ApiResponse.success(response));

        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "Canonical 데이터 조회")
    @GetMapping("/projects/{projectId}/canonical")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCanonical(
            @Parameter(description = "프로젝트 ID") @PathVariable Long projectId,
            Authentication authentication) {
        try {
            log.info("=== Canonical 조회: projectId={} ===", projectId);

            Pipeline pipeline = pipelineRepository
                    .findTopByProjectIdAndPipelineTypeOrderByCreatedAtDesc(projectId, "TRANSLATION")
                    .orElseThrow(() -> new RuntimeException("Canonical 데이터를 찾을 수 없습니다: " + projectId));

            if (pipeline.getSchemaResult() == null) {
                throw new RuntimeException("Canonical이 아직 생성되지 않았습니다.");
            }

            Map<String, Object> canonicalData = objectMapper.readValue(
                    pipeline.getSchemaResult(), 
                    Map.class
            );

            log.info("📊 Canonical 데이터 로드 완료");

            return ResponseEntity.ok(ApiResponse.success("Canonical 조회 성공", canonicalData));

        } catch (Exception e) {
            log.error("❌ Canonical 조회 실패: projectId={}", projectId, e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
    
    /**
     * Extract/FastAPI 응답에서 원하는 키 이름들 중 첫 번째 Map 값을 반환
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> pickMap(Map<String, Object> source, String... keys) {
        if (source == null) {
            return null;
        }
        for (String key : keys) {
            Object value = source.get(key);
            if (value instanceof Map) {
                return (Map<String, Object>) value;
            }
        }
        return null;
    }
    
    // ✅ 헬퍼 메서드: field_path에서 태그 추출
    private List<String> extractTagsFromFieldPath(String fieldPath) {
        if (fieldPath == null || fieldPath.isEmpty()) {
            return new ArrayList<>();
        }
        
        // "배합표-원료목록[2].기능" → ["배합표", "원료목록", "기능"]
        String normalized = fieldPath
                .replace("[", "-")
                .replace("]", "")
                .replace(".", "-");
        
        return Arrays.stream(normalized.split("-"))
                .filter(part -> !part.isEmpty() && !part.matches("\\d+"))
                .collect(java.util.stream.Collectors.toList());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildTranslationForFrontend(
            Map<String, Object> translation,
            String targetCountry,
            String jobId) {
        Map<String, Object> translationForFrontend = new HashMap<>();

        if (translation != null) {
            if (translation.containsKey("fields")) {
                translationForFrontend.put("fields", translation.get("fields"));
            } else {
                translationForFrontend.put("fields", translation);
            }
        }

        translationForFrontend.put("target_country", targetCountry);

        if (jobId != null) {
            translationForFrontend.put("job_id", jobId);
        }

        return translationForFrontend;
    }

    private Map<String, Object> buildDiagnosisForFrontend(
            Map<String, Object> diagnosis,
            String jobId) {
        return buildDiagnosisForFrontend(diagnosis, jobId, null);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildDiagnosisForFrontend(
            Map<String, Object> diagnosis,
            String jobId,
            Map<String, Object> checklist) {
        Map<String, Object> diagnosisForFrontend = new HashMap<>();

        Map<String, Object> summary = diagnosis != null
                ? (Map<String, Object>) diagnosis.get("summary")
                : null;
        if (summary == null) {
            summary = createEmptySummary();
        }
        diagnosisForFrontend.put("summary", summary);

        List<Map<String, Object>> results = diagnosis != null
                ? (List<Map<String, Object>>) diagnosis.get("results")
                : null;
        if (results == null) {
            results = new ArrayList<>();
        }

        List<Map<String, Object>> processedResults = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            Map<String, Object> result = results.get(i);
            Map<String, Object> processed = new HashMap<>();

            processed.put("id", result.getOrDefault("id", "finding-" + i));
            processed.put("title", result.getOrDefault("title", "규제 사항"));
            processed.put("severity", result.getOrDefault("severity", "warning"));
            processed.put("category", result.getOrDefault("category", "기타"));

            Map<String, Object> location = (Map<String, Object>) result.get("location");
            if (location != null) {
                processed.put("location", location);
            }

            List<String> affectedTags = (List<String>) result.get("affected_tags");
            if (affectedTags == null && location != null) {
                String fieldPath = (String) location.get("field_path");
                if (fieldPath != null) {
                    affectedTags = extractTagsFromFieldPath(fieldPath);
                }
            }
            processed.put("affected_tags", affectedTags != null ? affectedTags : new ArrayList<>());

            Object issue = result.get("issue");
            if (issue instanceof Map) {
                processed.put("issue", ((Map<?, ?>) issue).get("message"));
            } else {
                processed.put("issue", issue);
            }

            Map<String, Object> reference = (Map<String, Object>) result.get("reference");
            if (reference != null) {
                processed.put("reference", reference);
            }

            Map<String, Object> action = (Map<String, Object>) result.get("action");
            if (action != null) {
                processed.put("action", action);
            }

            processed.put("patch", result.get("patch"));

            processedResults.add(processed);
        }

        diagnosisForFrontend.put("results", processedResults);

        if (jobId != null) {
            diagnosisForFrontend.put("job_id", jobId);
        }
        if (checklist != null && !checklist.isEmpty()) {
            diagnosisForFrontend.put("checklist", checklist);
        }

        return diagnosisForFrontend;
    }

    private boolean isTranslationEmpty(Map<String, Object> translationData) {
        if (translationData == null) {
            return true;
        }
        Object fields = translationData.get("fields");
        if (fields instanceof Map) {
            return ((Map<?, ?>) fields).isEmpty();
        }
        return fields == null;
    }

    private boolean isDiagnosisEmpty(Map<String, Object> diagnosisData) {
        if (diagnosisData == null) {
            return true;
        }
        Object results = diagnosisData.get("results");
        if (results instanceof List) {
            // 빈 배열도 "이상 없음" 결과일 수 있으므로 완료된 상태로 본다.
            return false;
        }
        if (results != null) {
            return false;
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> summary = (Map<String, Object>) diagnosisData.get("summary");
        return summary == null || summary.isEmpty();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> refreshFromLabelJob(Pipeline pipeline) {
        String jobId = pipeline.getLabelJobId();
        if (jobId == null || jobId.isEmpty()) {
            log.warn("⚠️ LabelJob ID가 없어 FastAPI 재조회 불가");
            return Collections.emptyMap();
        }

        try {
            Map<String, Object> labelJob = fastAPIReportService.getLabelJob(jobId);
            if (labelJob == null) {
                return Collections.emptyMap();
            }

            Map<String, Object> translationRaw = (Map<String, Object>) labelJob.get("translation");
            Map<String, Object> diagnosisRaw = (Map<String, Object>) labelJob.get("diagnosis");
            String targetCountry = (String) labelJob.getOrDefault(
                    "target_country",
                    pipeline.getProject() != null ? pipeline.getProject().getCountry() : "US"
            );

            Map<String, Object> translationData = null;
            Map<String, Object> diagnosisData = null;

            if (translationRaw != null) {
                translationData = buildTranslationForFrontend(translationRaw, targetCountry, jobId);
                pipeline.setTranslationResult(objectMapper.writeValueAsString(translationData));
            }

            Map<String, Object> checklist = readChecklistResult(pipeline);

            if (diagnosisRaw != null) {
                diagnosisData = buildDiagnosisForFrontend(diagnosisRaw, jobId, checklist);
                pipeline.setDiagnosisResult(objectMapper.writeValueAsString(diagnosisData));
            }

            pipelineRepository.save(pipeline);

            Map<String, Object> refreshed = new HashMap<>();
            if (translationData != null) {
                refreshed.put("translation", translationData);
            }
            if (diagnosisData != null) {
                refreshed.put("diagnosis", diagnosisData);
            }
            return refreshed;

        } catch (Exception e) {
            log.error("❌ FastAPI LabelJob 재로딩 실패: jobId={}", jobId, e);
            return Collections.emptyMap();
        }
    }

    /**
     * FastAPI LabelJob이 비어있을 때 canonical을 이용해 재실행
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> rerunLabelJob(Pipeline pipeline) {
        try {
            if (pipeline.getSchemaResult() == null) {
                log.warn("⚠️ schemaResult가 없어 LabelJob 재실행 불가");
                return Collections.emptyMap();
            }

            Map<String, Object> canonical = objectMapper.readValue(
                    pipeline.getSchemaResult(),
                    Map.class
            );
            Map<String, Object> checklist = readChecklistResult(pipeline);
            Map<String, Object> canonicalForJob = buildCanonicalForLabelJob(checklist, canonical);

            String targetCountry = pipeline.getProject() != null
                    ? pipeline.getProject().getCountry()
                    : "US";

            Map<String, Object> request = new HashMap<>();
            request.put("canonical", canonicalForJob);
            request.put("base_language", "ko");
            request.put("target_language", "en");

            String diagnosisUrl = diagnosisApiBase + "/api/v1/label-jobs?target_country=" + targetCountry;
            log.info("▶ LabelJob 재실행: {}", diagnosisUrl);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(diagnosisUrl, entity, Map.class);
            Map<String, Object> body = response.getBody();
            if (body == null) {
                log.warn("⚠️ LabelJob 재실행 응답이 비어있습니다");
                return Collections.emptyMap();
            }

            String jobId = body.get("job_id") != null
                    ? body.get("job_id").toString()
                    : body.get("jobId") != null
                        ? body.get("jobId").toString()
                        : null;

            if (jobId != null) {
                pipeline.setLabelJobId(jobId);
            }

            Map<String, Object> translationRaw = (Map<String, Object>) body.get("translation");
            Map<String, Object> diagnosisRaw = (Map<String, Object>) body.get("diagnosis");

            Map<String, Object> translationData = null;
            Map<String, Object> diagnosisData = null;

            if (translationRaw != null) {
                translationData = buildTranslationForFrontend(translationRaw, targetCountry, jobId);
                pipeline.setTranslationResult(objectMapper.writeValueAsString(translationData));
            }

            if (diagnosisRaw != null) {
                diagnosisData = buildDiagnosisForFrontend(diagnosisRaw, jobId, checklist);
                pipeline.setDiagnosisResult(objectMapper.writeValueAsString(diagnosisData));
            }

            pipelineRepository.save(pipeline);

            Map<String, Object> result = new HashMap<>();
            if (translationData != null) {
                result.put("translation", translationData);
            }
            if (diagnosisData != null) {
                result.put("diagnosis", diagnosisData);
            }
            return result;

        } catch (Exception e) {
            log.error("❌ LabelJob 재실행 실패", e);
            return Collections.emptyMap();
        }
    }
    
    @SuppressWarnings("unchecked")
    private Map<String, Object> readChecklistResult(Pipeline pipeline) {
        if (pipeline.getChecklistResult() == null || pipeline.getChecklistResult().isEmpty()) {
            return null;
        }

        try {
            return objectMapper.readValue(pipeline.getChecklistResult(), Map.class);
        } catch (Exception e) {
            log.warn("⚠️ checklistResult 파싱 실패: {}", e.getMessage());
            return null;
        }
    }

    /**
     * /regulatory-fields 응답을 기반으로 LabelJob용 canonical payload 생성
     * - required_fields를 path → value 맵으로 변환
     * - 비어있으면 원본 canonical을 그대로 사용
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> buildCanonicalForLabelJob(
            Map<String, Object> regulatoryResult,
            Map<String, Object> canonical) {

        if (regulatoryResult == null) {
            return canonical;
        }

        Object requiredObj = regulatoryResult.get("required_fields");
        if (!(requiredObj instanceof List<?> requiredList) || requiredList.isEmpty()) {
            return canonical;
        }

        Map<String, Object> fields = new HashMap<>();
        for (Object item : requiredList) {
            if (!(item instanceof Map<?, ?> map)) {
                continue;
            }
            Object pathObj = map.get("path");
            if (!(pathObj instanceof String path) || path.isEmpty()) {
                continue;
            }
            Object value = map.get("value");
            fields.put(path, value);
        }

        if (fields.isEmpty()) {
            return canonical;
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("schema_version", canonical.getOrDefault("schema_version", "v1"));
        payload.put("fields", fields);
        return payload;
    }
    
    // ✅ 빈 summary 생성
    private Map<String, Object> createEmptySummary() {
        Map<String, Object> summary = new HashMap<>();
        summary.put("total_items", 0);
        summary.put("pass_items", 0);
        summary.put("warning_items", 0);
        summary.put("critical_items", 0);
        summary.put("missing_items", 0);
        return summary;
    }
}
