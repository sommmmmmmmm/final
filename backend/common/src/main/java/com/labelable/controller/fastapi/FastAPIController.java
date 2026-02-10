package com.labelable.controller.fastapi;

import com.labelable.dto.ApiResponse;
import com.labelable.service.S3Service;
import com.labelable.service.fastapi.FastAPIService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Tag(name = "FastAPI 직접 호출 API")
@RestController
@RequestMapping("/api/fastapi")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class FastAPIController {

    private final FastAPIService fastAPIService;
    private final S3Service s3Service;

    @Operation(summary = "데이터 추출 (Extract)")
    @PostMapping("/extract")
    public ResponseEntity<ApiResponse<Map<String, Object>>> extract(
            @RequestBody Map<String, Object> request,
            Authentication authentication) {
        try {
            log.info("===== Extract 요청 시작 =====");
            
            Object filePathsObj = request.get("filePaths");
            log.info("받은 filePaths: {}", filePathsObj);
            
            List<String> filePaths;
            
            // ✅ List, String, 또는 콤마 구분 문자열 모두 지원
            if (filePathsObj instanceof List) {
                filePaths = (List<String>) filePathsObj;
            } else if (filePathsObj instanceof String) {
                String filePathsStr = (String) filePathsObj;
                // 콤마로 구분된 문자열을 List로 변환
                filePaths = Arrays.stream(filePathsStr.split(","))
                        .map(String::trim)
                        .filter(path -> !path.isEmpty())
                        .collect(Collectors.toList());
            } else {
                throw new RuntimeException("filePaths는 List 또는 String이어야 합니다.");
            }
            
            log.info("파싱된 파일 개수: {}", filePaths.size());
            for (int i = 0; i < filePaths.size(); i++) {
                log.info("  [{}] {}", i, filePaths.get(i));
            }
            
            Map<String, Object> result = fastAPIService.extractFromFiles(filePaths);
            log.info("FastAPI 응답 키: {}", result.keySet());
            
            // ✅ field_source_provenance → perSourceProvenance 변환
            Map<String, Object> converted = new HashMap<>();
            
            // per_source_fields → perSourceFields
            Object perSourceFields = result.get("per_source_fields");
            if (perSourceFields != null) {
                log.info("✅ per_source_fields 발견");
                converted.put("perSourceFields", perSourceFields);
            }
            
            // ⚠️ FastAPI는 field_source_provenance를 반환!
            Object fieldSourceProvenance = result.get("field_source_provenance");
            if (fieldSourceProvenance != null) {
                log.info("✅ field_source_provenance → perSourceProvenance 변환");
                converted.put("perSourceProvenance", fieldSourceProvenance);
            }
            
            // per_source_provenance도 지원 (예전 버전)
            Object perSourceProvenance = result.get("per_source_provenance");
            if (perSourceProvenance != null && !converted.containsKey("perSourceProvenance")) {
                log.info("✅ per_source_provenance → perSourceProvenance 변환");
                converted.put("perSourceProvenance", perSourceProvenance);
            }
            
            // stats, errors도 포함
            if (result.containsKey("stats")) {
                converted.put("stats", result.get("stats"));
            }
            if (result.containsKey("errors")) {
                converted.put("errors", result.get("errors"));
            }
            
            log.info("변환된 응답 키: {}", converted.keySet());
            log.info("✅ Extract 성공");
            
            return ResponseEntity.ok(ApiResponse.success("데이터 추출 완료", converted));
            
        } catch (Exception e) {
            log.error("❌ Extract 실패", e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "Canonical 생성")
    @PostMapping("/canonical")
    public ResponseEntity<ApiResponse<Map<String, Object>>> createCanonical(
            @RequestBody Map<String, Object> request,
            Authentication authentication) {
        try {
            log.info("===== Canonical 요청 시작 =====");
            
            Map<String, Object> perSourceFields = (Map<String, Object>) request.get("perSourceFields");
            Map<String, Object> perSourceProvenance = (Map<String, Object>) request.get("perSourceProvenance");
            
            if (perSourceFields == null || perSourceProvenance == null) {
                log.error("❌ perSourceFields 또는 perSourceProvenance가 null");
                return ResponseEntity.badRequest()
                    .body(ApiResponse.error("perSourceFields와 perSourceProvenance는 필수입니다."));
            }
            
            log.info("✅ 요청 데이터 확인:");
            log.info("- perSourceFields 소스 개수: {}", perSourceFields.size());
            log.info("- perSourceProvenance 필드 개수: {}", perSourceProvenance.size());
            
            Map<String, Object> result = fastAPIService.createCanonical(
                perSourceFields, perSourceProvenance
            );
            
            log.info("FastAPI 응답 키: {}", result.keySet());
            
            // ✅ snake_case → camelCase 변환
            Map<String, Object> converted = new HashMap<>(result);
            
            // field_tags → fieldTags
            if (result.containsKey("field_tags")) {
                converted.put("fieldTags", result.get("field_tags"));
            }
            
            // pdf_report → pdfReport
            if (result.containsKey("pdf_report")) {
                converted.put("pdfReport", result.get("pdf_report"));
            }
            
            // pdf_error → pdfError
            if (result.containsKey("pdf_error")) {
                converted.put("pdfError", result.get("pdf_error"));
            }
            
            // ✅ S3 URI를 Presigned URL로 변환
            String pdfPath = (String) result.get("pdf_report");
            if (pdfPath != null) {
                log.info("PDF 경로 원본: {}", pdfPath);
                
                if (pdfPath.startsWith("s3://")) {
                    try {
                        // S3 URI에서 Key 추출
                        String s3Key = s3Service.extractKeyFromS3Uri(pdfPath);
                        log.info("S3 Key 추출: {}", s3Key);
                        
                        // Presigned URL 생성 (24시간 유효)
                        String presignedUrl = s3Service.generatePresignedUrl(s3Key, 24);
                        converted.put("pdfUrl", presignedUrl);
                        
                        log.info("✅ Presigned URL 생성 완료");
                    } catch (Exception e) {
                        log.error("❌ Presigned URL 생성 실패", e);
                        converted.put("pdfError", "S3 URL 변환 실패: " + e.getMessage());
                    }
                } else {
                    log.warn("⚠️ S3 경로가 아닙니다: {}", pdfPath);
                }
            } else {
                log.warn("⚠️ pdf_report 필드 없음");
            }
            
            log.info("변환된 응답 키: {}", converted.keySet());
            log.info("✅ Canonical 성공");
            
            return ResponseEntity.ok(ApiResponse.success("Canonical 생성 완료", converted));
            
        } catch (Exception e) {
            log.error("❌ Canonical 실패", e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
}