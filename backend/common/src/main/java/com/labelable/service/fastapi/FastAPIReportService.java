package com.labelable.service.fastapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class FastAPIReportService {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${fastapi.report-url:${fastapi.diagnosis-url:${fastapi.base-url}}}")
    private String reportApiBaseUrl;

    /**
     * 사용자 선택 반영 (진단 결과)
     * PATCH /api/v1/label-jobs/{job_id}/diagnosis
     */
    public Map<String, Object> updateUserSelections(String jobId, Map<String, Boolean> appliedPatches) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId + "/diagnosis";
            
            Map<String, Object> request = new HashMap<>();
            request.put("applied_patches", appliedPatches);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            log.info("📤 사용자 선택 반영: {}", url);
            log.info("📤 요청 데이터: {}", appliedPatches);
            
            ResponseEntity<Map> response = restTemplate.exchange(
                url, HttpMethod.PATCH, entity, Map.class
            );
            
            Map<String, Object> result = response.getBody();
            log.info("✅ 사용자 선택 반영 완료");
            
            return result;

        } catch (Exception e) {
            log.error("❌ 사용자 선택 반영 실패: jobId={}", jobId, e);
            throw new RuntimeException("사용자 선택 반영 실패: " + e.getMessage(), e);
        }
    }

    /**
     * JSON 최종 보고서 생성
     * POST /api/v1/label-jobs/{job_id}/report
     * 
     * 응답 구조:
     * {
     *   "job_id": "string",
     *   "report_id": "string",
     *   "generated_at": "string",
     *   "report_version": "1.0",
     *   "metadata": { product_name, target_country, label_language, ... },
     *   "summary": { total_items, pass_items, warning_items, ... },
     *   "sections": [ { error_id, category, severity, ... } ],
     *   "regulation_index": [ { regulation, issue_count, ... } ]
     * }
     */
    public Map<String, Object> generateFinalReport(String jobId) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId + "/report";
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> entity = new HttpEntity<>(headers);

            log.info("📤 최종 보고서 생성 요청: {}", url);
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            
            Map<String, Object> result = response.getBody();
            
            if (result != null) {
                log.info("✅ 최종 보고서 생성 완료");
                log.info("📊 report_id: {}", result.get("report_id"));
                log.info("📊 generated_at: {}", result.get("generated_at"));
                
                // 요약 정보 로깅
                Map<String, Object> summary = (Map<String, Object>) result.get("summary");
                if (summary != null) {
                    log.info("📊 summary: total={}, critical={}, warning={}, fixed={}, unfixed={}", 
                            summary.get("issues_total"),
                            summary.get("critical_items"),
                            summary.get("warning_items"),
                            summary.get("issues_fixed"),
                            summary.get("issues_unfixed"));
                }
                
                // 섹션 개수 로깅
                List<Map<String, Object>> sections = (List<Map<String, Object>>) result.get("sections");
                if (sections != null) {
                    log.info("📊 sections: {}개", sections.size());
                }
            }
            
            return result;

        } catch (Exception e) {
            log.error("❌ 최종 보고서 생성 실패: jobId={}", jobId, e);
            throw new RuntimeException("최종 보고서 생성 실패: " + e.getMessage(), e);
        }
    }

    /**
     * PDF 최종 보고서 생성 및 다운로드
     * GET /api/v1/label-jobs/{job_id}/report/pdf
     * 
     * Content-Type: application/pdf
     * A4 크기, 한글 지원, 북마크 포함
     */
    public byte[] generatePdfReport(String jobId) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId + "/report/pdf";
            
            log.info("📤 PDF 보고서 생성 요청: {}", url);
            
            HttpHeaders headers = new HttpHeaders();
            headers.setAccept(Collections.singletonList(MediaType.APPLICATION_PDF));
            HttpEntity<String> entity = new HttpEntity<>(headers);
            
            ResponseEntity<byte[]> response = restTemplate.exchange(
                url, HttpMethod.GET, entity, byte[].class
            );
            
            byte[] pdfBytes = response.getBody();
            
            if (pdfBytes != null && pdfBytes.length > 0) {
                log.info("✅ PDF 보고서 생성 완료: {} KB ({} bytes)", 
                        pdfBytes.length / 1024, 
                        pdfBytes.length);
            } else {
                log.error("❌ PDF 데이터가 비어있음");
                throw new RuntimeException("PDF 생성 실패: 빈 응답");
            }
            
            return pdfBytes;

        } catch (Exception e) {
            log.error("❌ PDF 보고서 생성 실패: jobId={}", jobId, e);
            throw new RuntimeException("PDF 보고서 생성 실패: " + e.getMessage(), e);
        }
    }

    /**
     * LabelJob 조회
     * GET /api/v1/label-jobs/{job_id}
     * 
     * 응답 구조:
     * {
     *   "job_id": "string",
     *   "input_original": {},
     *   "translation": { fields, target_country, translated_at },
     *   "diagnosis": { summary, results, ... },
     *   "status": "created|processing|completed|failed",
     *   "created_at": "string",
     *   "updated_at": "string"
     * }
     */
    public Map<String, Object> getLabelJob(String jobId) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId;
            
            log.info("📤 LabelJob 조회 요청: {}", url);
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            
            Map<String, Object> result = response.getBody();
            
            if (result != null) {
                log.info("✅ LabelJob 조회 완료");
                log.info("📊 job_id: {}", result.get("job_id"));
                log.info("📊 status: {}", result.get("status"));
                log.info("📊 created_at: {}", result.get("created_at"));
                log.info("📊 updated_at: {}", result.get("updated_at"));
            }
            
            return result;

        } catch (Exception e) {
            log.error("❌ LabelJob 조회 실패: jobId={}", jobId, e);
            throw new RuntimeException("LabelJob 조회 실패: " + e.getMessage(), e);
        }
    }

    /**
     * 번역 결과 조회
     * GET /api/v1/label-jobs/{job_id}/translation
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getTranslation(String jobId) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId + "/translation";

            log.info("📤 LabelJob 번역 조회 요청: {}", url);
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);

            Map<String, Object> body = response.getBody();
            if (body == null) {
                return null;
            }

            Object translation = body.get("translation");
            if (translation instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) translation;
                log.info("✅ 번역 조회 완료 (jobId={})", jobId);
                return map;
            }

            log.warn("⚠️ 번역 응답 포맷이 예상과 다릅니다: {}", body.keySet());
            return null;

        } catch (Exception e) {
            log.error("❌ 번역 조회 실패: jobId={}", jobId, e);
            return null;
        }
    }

    /**
     * 진단 결과 조회
     * GET /api/v1/label-jobs/{job_id}/diagnosis
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getDiagnosis(String jobId) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId + "/diagnosis";

            log.info("📤 LabelJob 진단 조회 요청: {}", url);
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);

            Map<String, Object> body = response.getBody();
            if (body == null) {
                return null;
            }

            Object diagnosis = body.get("diagnosis");
            if (diagnosis instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) diagnosis;
                log.info("✅ 진단 조회 완료 (jobId={})", jobId);
                return map;
            }

            log.warn("⚠️ 진단 응답 포맷이 예상과 다릅니다: {}", body.keySet());
            return null;

        } catch (Exception e) {
            log.error("❌ 진단 조회 실패: jobId={}", jobId, e);
            return null;
        }
    }

    /**
     * LabelJob 삭제 (테스트용)
     * DELETE /api/v1/label-jobs/{job_id}
     */
    public void deleteLabelJob(String jobId) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId;
            
            log.info("📤 LabelJob 삭제 요청: {}", url);
            restTemplate.delete(url);
            
            log.info("✅ LabelJob 삭제 완료: {}", jobId);

        } catch (Exception e) {
            log.error("❌ LabelJob 삭제 실패: jobId={}", jobId, e);
            throw new RuntimeException("LabelJob 삭제 실패: " + e.getMessage(), e);
        }
    }

    /**
     * [디버그/QA 전용] LabelJob 직접 생성
     * POST /api/v1/label-jobs/{job_id}/debug/create
     * 
     * 테스트 목적으로 LabelJob을 직접 생성할 때 사용
     */
    public Map<String, Object> createLabelJobDebug(String jobId, Map<String, Object> labelJobData) {
        try {
            String url = reportApiBaseUrl + "/api/v1/label-jobs/" + jobId + "/debug/create";
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(labelJobData, headers);

            log.info("📤 [디버그] LabelJob 생성 요청: {}", url);
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            
            Map<String, Object> result = response.getBody();
            log.info("✅ [디버그] LabelJob 생성 완료: {}", jobId);
            
            return result;

        } catch (Exception e) {
            log.error("❌ [디버그] LabelJob 생성 실패: jobId={}", jobId, e);
            throw new RuntimeException("[디버그] LabelJob 생성 실패: " + e.getMessage(), e);
        }
    }

    /**
     * Health Check
     * GET /health
     */
    public Map<String, Object> healthCheck() {
        try {
            String url = reportApiBaseUrl + "/health";
            
            log.info("📤 Health Check: {}", url);
            ResponseEntity<Map> response = restTemplate.getForEntity(url, Map.class);
            
            Map<String, Object> result = response.getBody();
            log.info("✅ Health Check 성공: {}", result);
            
            return result;

        } catch (Exception e) {
            log.error("❌ Health Check 실패", e);
            throw new RuntimeException("Health Check 실패: " + e.getMessage(), e);
        }
    }
}
