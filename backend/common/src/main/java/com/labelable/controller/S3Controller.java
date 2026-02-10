package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.service.S3Service;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Tag(name = "S3 API", description = "S3 파일 접근 및 Presigned URL 생성 API")
@RestController
@RequestMapping("/api/s3")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class S3Controller {

    private final S3Service s3Service;

    @Operation(summary = "S3 Presigned URL 생성", 
               description = "S3 경로를 받아서 24시간 유효한 Presigned URL을 생성합니다. " +
                           "이 URL을 통해 브라우저에서 직접 파일에 접근할 수 있습니다.")
    @PostMapping("/presigned-url")
    public ResponseEntity<ApiResponse<Map<String, String>>> getPresignedUrl(
            @RequestBody Map<String, String> request,
            Authentication authentication) {
        try {
            String s3Path = request.get("s3Path");
            
            if (s3Path == null || s3Path.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(ApiResponse.error("s3Path가 필요합니다."));
            }
            
            log.info("=== Presigned URL 요청 ===");
            log.info("S3 경로: {}", s3Path);
            
            // S3 URI에서 Key 추출 (s3://bucket/path/file.pdf → path/file.pdf)
            String s3Key = s3Service.extractKeyFromS3Uri(s3Path);
            log.info("S3 Key 추출: {}", s3Key);
            
            // Presigned URL 생성 (24시간 유효)
            String presignedUrl = s3Service.generatePresignedUrl(s3Key, 24);
            
            Map<String, String> result = new HashMap<>();
            result.put("url", presignedUrl);
            
            log.info("✅ Presigned URL 생성 완료");
            
            return ResponseEntity.ok(ApiResponse.success("Presigned URL 생성 완료", result));
            
        } catch (Exception e) {
            log.error("❌ Presigned URL 생성 실패", e);
            return ResponseEntity.badRequest()
                .body(ApiResponse.error("Presigned URL 생성 실패: " + e.getMessage()));
        }
    }
}