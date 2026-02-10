package com.labelable.service.fastapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class FastAPIService {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${fastapi.base-url}")
    private String fastApiBaseUrl;

    /**
     * ✅ 다중 파일 Extract - multipart/form-data 사용
     * OpenAPI 스펙: multipart/form-data
     * - files: binary[] (required)
     * - schemas_path: string (default: "configs/sections.yaml")
     */
    public Map<String, Object> extract(List<String> filePaths) {
        return extractFromFiles(filePaths);
    }

    public Map<String, Object> extractFromFiles(List<String> filePaths) {
        log.info("=== FastAPI Extract 호출 ({}개 파일) ===", filePaths.size());
        
        for (String path : filePaths) {
            log.info("  - {}", path);
        }
        
        try {
            String url = fastApiBaseUrl + "/extract";
            
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);

            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            
            // ✅ files 파라미터에 파일 추가
            for (String filePath : filePaths) {
                File file = new File(filePath);
                if (!file.exists()) {
                    log.error("❌ 파일을 찾을 수 없습니다: {}", filePath);
                    throw new RuntimeException("파일을 찾을 수 없습니다: " + filePath);
                }
                
                log.info("파일 추가: {} (크기: {} bytes, 절대경로: {})", 
                        file.getName(), file.length(), file.getAbsolutePath());
                
                FileSystemResource fileResource = new FileSystemResource(file);
                body.add("files", fileResource);
            }
            
            // schemas_path 파라미터 추가 (선택 사항)
            body.add("schemas_path", "configs/sections.yaml");

            HttpEntity<MultiValueMap<String, Object>> entity = 
                new HttpEntity<>(body, headers);
            
            log.info("📤 FastAPI 요청: {}", url);
            log.info("📤 요청 헤더: {}", headers);
            log.info("📤 요청 바디 keys: {}", body.keySet());
            log.info("📤 files 개수: {}", body.get("files") != null ? body.get("files").size() : 0);
            
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> result = response.getBody();
            
            log.info("✅ FastAPI Extract 성공");
            if (result != null) {
                log.info("  응답 keys: {}", result.keySet());
                
                if (result.containsKey("per_source_fields")) {
                    Map<?, ?> perSourceFields = (Map<?, ?>) result.get("per_source_fields");
                    log.info("  - 소스 개수: {}", perSourceFields.size());
                }
            }
            
            return result;
            
        } catch (org.springframework.web.client.HttpClientErrorException e) {
            log.error("❌ FastAPI Extract 실패 (4xx)");
            log.error("상태 코드: {}", e.getStatusCode());
            log.error("응답 본문: {}", e.getResponseBodyAsString());
            throw new RuntimeException("데이터 추출 실패: " + e.getStatusCode() + ": " + e.getResponseBodyAsString(), e);
        } catch (Exception e) {
            log.error("❌ FastAPI Extract 실패", e);
            throw new RuntimeException("데이터 추출 실패: " + e.getMessage(), e);
        }
    }

    /**
     * FastAPI /consistency 엔드포인트 호출
     * OpenAPI 스펙: application/json
     * ConsistencyRequest: { per_source_fields, per_source_provenance, schemas_path, tolerance, priority }
     */
    public Map<String, Object> checkConsistency(
            Map<String, Object> perSourceFields,
            Map<String, Object> perSourceProvenance) {
        
        try {
            Map<String, Object> request = new HashMap<>();
            request.put("per_source_fields", perSourceFields);
            request.put("per_source_provenance", perSourceProvenance);
            request.put("schemas_path", "configs/sections.yaml");

            log.info("FastAPI /consistency 호출");
            log.debug("Request: {}", objectMapper.writeValueAsString(request));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            String url = fastApiBaseUrl + "/consistency";
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            
            log.info("FastAPI /consistency 응답 성공");
            return response.getBody();

        } catch (Exception e) {
            log.error("FastAPI /consistency 호출 실패", e);
            throw new RuntimeException("FastAPI consistency 호출 실패: " + e.getMessage(), e);
        }
    }

    /**
     * FastAPI /canonical 엔드포인트 호출
     * OpenAPI 스펙: application/json
     * ConsistencyRequest: { per_source_fields, per_source_provenance, schemas_path, tolerance, priority }
     * 
     * Response에 pdf_report 경로 포함됨!
     */
    public Map<String, Object> createCanonical(
        Map<String, Object> perSourceFields,
        Map<String, Object> perSourceProvenance) {
    
        try {
            Map<String, Object> request = new HashMap<>();
            request.put("per_source_fields", perSourceFields);
            request.put("per_source_provenance", perSourceProvenance);
            request.put("schemas_path", "configs/sections.yaml");

            log.info("===== FastAPI /canonical 호출 시작 =====");
            log.info("요청 URL: {}/canonical", fastApiBaseUrl);
            log.debug("요청 본문: {}", objectMapper.writeValueAsString(request));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            String url = fastApiBaseUrl + "/canonical";
            
            // ✅ 타임아웃 로깅
            long startTime = System.currentTimeMillis();
            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            long duration = System.currentTimeMillis() - startTime;
            
            Map<String, Object> result = response.getBody();
            
            log.info("===== FastAPI /canonical 응답 성공 =====");
            log.info("응답 시간: {}ms", duration);
            log.info("응답 상태: {}", response.getStatusCode());
            
            if (result != null) {
                log.info("응답 키: {}", result.keySet());
                
                // S3 URL 확인
                if (result.containsKey("pdf_url")) {
                    log.info("✅ S3 PDF URL: {}", result.get("pdf_url"));
                } else if (result.containsKey("pdf_report")) {
                    log.warn("⚠️ 로컬 PDF 경로만 있음: {}", result.get("pdf_report"));
                } else {
                    log.error("❌ PDF 정보 없음!");
                }
            }
            
            return result;

        } catch (org.springframework.web.client.ResourceAccessException e) {
            log.error("===== FastAPI 연결 실패 =====");
            log.error("원인: 타임아웃 또는 네트워크 문제");
            log.error("FastAPI URL: {}", fastApiBaseUrl);
            log.error("에러: {}", e.getMessage());
            throw new RuntimeException("FastAPI 서버에 연결할 수 없습니다. 서버 상태를 확인하세요.", e);
            
        } catch (org.springframework.web.client.HttpServerErrorException e) {
            log.error("===== FastAPI 서버 에러 (5xx) =====");
            log.error("상태 코드: {}", e.getStatusCode());
            log.error("응답 본문: {}", e.getResponseBodyAsString());
            throw new RuntimeException("FastAPI 서버 내부 오류: " + e.getStatusCode(), e);
            
        } catch (org.springframework.web.client.HttpClientErrorException e) {
            log.error("===== FastAPI 클라이언트 에러 (4xx) =====");
            log.error("상태 코드: {}", e.getStatusCode());
            log.error("응답 본문: {}", e.getResponseBodyAsString());
            throw new RuntimeException("FastAPI 요청 오류: " + e.getStatusCode(), e);
            
        } catch (Exception e) {
            log.error("===== FastAPI /canonical 호출 실패 =====", e);
            throw new RuntimeException("FastAPI canonical 호출 실패: " + e.getMessage(), e);
        }
    }

    /**
     * FastAPI /regulatory-fields 엔드포인트 호출
     * 요청: { country_code, canonical_output }
     * canonical_output은 /canonical 응답 전체를 전달
     */
    public Map<String, Object> fetchRegulatoryFields(
            String countryCode,
            Map<String, Object> canonicalOutput) {
        try {
            Map<String, Object> request = new HashMap<>();
            request.put("country_code", countryCode);
            request.put("canonical_output", canonicalOutput);

            log.info("===== FastAPI /regulatory-fields 호출 시작 =====");
            log.info("country_code: {}", countryCode);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);

            String url = fastApiBaseUrl + "/regulatory-fields";

            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            Map<String, Object> result = response.getBody();

            log.info("===== FastAPI /regulatory-fields 응답 성공 =====");
            if (result != null) {
                log.info("응답 키: {}", result.keySet());
                log.info("source: {}", result.get("source"));
                Object requiredFields = result.get("required_fields");
                if (requiredFields instanceof List) {
                    log.info("required_fields 개수: {}", ((List<?>) requiredFields).size());
                }
            }

            return result;
        } catch (Exception e) {
            log.error("===== FastAPI /regulatory-fields 호출 실패 =====", e);
            throw new RuntimeException("FastAPI regulatory-fields 호출 실패: " + e.getMessage(), e);
        }
    }
}
