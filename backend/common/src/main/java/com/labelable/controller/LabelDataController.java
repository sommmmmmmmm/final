package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.dto.LabelDataDTO;
import com.labelable.repository.LabelDataRepository;
import com.labelable.service.LabelDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "라벨 데이터 API", description = "라벨링 데이터 조회 및 관리 API")
@RestController
@RequestMapping("/api/label-data")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class LabelDataController {

    private final LabelDataService labelDataService;
    private final LabelDataRepository labelDataRepository;

    @Operation(summary = "프로젝트의 라벨 데이터 목록 조회", description = "특정 프로젝트에 속한 모든 라벨 데이터를 조회합니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "프로젝트를 찾을 수 없음")
    })
    @GetMapping("/project/{projectId}")
    public ResponseEntity<ApiResponse<LabelDataDTO.ListResponse>> getProjectLabelData(
            @Parameter(description = "프로젝트 ID", required = true, example = "1") 
            @PathVariable Long projectId) {
        try {
            log.info("=== 라벨 데이터 조회 요청: projectId={} ===", projectId);
            LabelDataDTO.ListResponse response = labelDataService.getProjectLabelData(projectId);
            log.info("✅ 조회 성공: {} 개", response.getTotalCount());
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            log.error("❌ 조회 실패: projectId={}", projectId, e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "특정 라벨 데이터 상세 조회")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<LabelDataDTO.Response>> getLabelData(
            @Parameter(description = "라벨 데이터 ID", required = true, example = "1") 
            @PathVariable Long id) {
        try {
            LabelDataDTO.Response response = labelDataService.getLabelData(id);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
    
    @Operation(summary = "프로젝트의 원본 데이터 조회")
    @GetMapping("/project/{projectId}/source-data")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getSourceData(
            @Parameter(description = "프로젝트 ID", required = true, example = "1") 
            @PathVariable Long projectId,
            Authentication authentication) {
        try {
            Map<String, Object> sourceData = labelDataService.getSourceData(projectId);
            return ResponseEntity.ok(ApiResponse.success("원본 데이터 조회 성공", sourceData));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
    
    @Operation(summary = "프로젝트의 라벨 데이터 일괄 저장")
    @PostMapping("/project/{projectId}/batch")
    public ResponseEntity<ApiResponse<List<LabelDataDTO.Response>>> saveLabelDataBatch(
            @Parameter(description = "프로젝트 ID", required = true) 
            @PathVariable Long projectId,
            @RequestBody List<LabelDataDTO.CreateRequest> labelDataList,
            Authentication authentication) {
        try {
            log.info("=== 라벨 데이터 일괄 저장 시작: projectId={}, count={} ===", 
                    projectId, labelDataList.size());
            
            List<LabelDataDTO.Response> savedData = labelDataService.saveLabelDataBatch(
                    projectId, labelDataList);
            
            log.info("✅ 저장 성공: {} 개", savedData.size());
            
            return ResponseEntity.ok(
                    ApiResponse.success("라벨 데이터 저장 완료", savedData));
        } catch (Exception e) {
            log.error("❌ 저장 실패: projectId={}", projectId, e);
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
    
    @DeleteMapping("/project/{projectId}")
    @Operation(summary = "프로젝트의 모든 라벨 데이터 삭제")
    public ResponseEntity<ApiResponse<String>> deleteProjectLabelData(
            @Parameter(description = "프로젝트 ID") @PathVariable Long projectId,
            Authentication authentication) {
        
        log.info("=== 프로젝트 라벨 데이터 삭제: projectId={} ===", projectId);
        
        try {
            labelDataRepository.deleteByProjectId(projectId);
            
            log.info("✅ 라벨 데이터 삭제 완료: projectId={}", projectId);
            
            return ResponseEntity.ok(
                ApiResponse.success("라벨 데이터 삭제 완료")
            );
        } catch (Exception e) {
            log.error("❌ 라벨 데이터 삭제 실패: projectId={}", projectId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("라벨 데이터 삭제 실패: " + e.getMessage()));
        }
    }
}