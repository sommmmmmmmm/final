package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.dto.PipelineDTO;
import com.labelable.service.PipelineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "파이프라인 API", description = "데이터 분석 파이프라인 실행 및 결과 조회 API")
@RestController
@RequestMapping("/api/pipelines")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class PipelineController {

    private final PipelineService pipelineService;

    @Operation(summary = "파이프라인 실행", 
               description = "AI 분석 파이프라인을 실행합니다. " +
                           "프로젝트 ID와 파이프라인 타입(ANALYSIS)을 지정하여 " +
                           "라벨 데이터 검증 및 정합성 체크를 수행합니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "200", 
                description = "파이프라인 실행 시작됨"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "400", 
                description = "잘못된 요청 파라미터"
            )
    })
    @PostMapping("/execute")
    public ResponseEntity<ApiResponse<PipelineDTO.Response>> executePipeline(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "파이프라인 실행 요청 (projectId, pipelineType: ANALYSIS)"
            ) 
            @RequestBody PipelineDTO.ExecuteRequest request,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            PipelineDTO.Response response = pipelineService.executePipeline(email, request);
            return ResponseEntity.ok(ApiResponse.success("파이프라인 실행 시작", response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "파이프라인 상태 조회", 
               description = "실행 중인 파이프라인의 현재 상태와 진행률을 조회합니다. " +
                           "상태: PENDING(대기), RUNNING(실행중), COMPLETED(완료), FAILED(실패)")
    @GetMapping("/{id}/status")
    public ResponseEntity<ApiResponse<PipelineDTO.Response>> getPipelineStatus(
            @Parameter(description = "파이프라인 ID", required = true, example = "1") 
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            PipelineDTO.Response response = pipelineService.getPipelineStatus(email, id);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "파이프라인 실행 결과 조회", 
               description = "완료된 파이프라인의 분석 결과를 조회합니다. " +
                           "검증 결과, 오류 항목, 통계 정보 등이 포함됩니다.")
    @GetMapping("/{id}/result")
    public ResponseEntity<ApiResponse<PipelineDTO.ResultResponse>> getPipelineResult(
            @Parameter(description = "파이프라인 ID", required = true, example = "1") 
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            PipelineDTO.ResultResponse response = pipelineService.getPipelineResult(email, id);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "파이프라인 중단", 
               description = "실행 중인 파이프라인을 중단합니다.")
    @PostMapping("/{id}/stop")
    public ResponseEntity<ApiResponse<Void>> stopPipeline(
            @Parameter(description = "중단할 파이프라인 ID", required = true, example = "1") 
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            pipelineService.stopPipeline(email, id);
            return ResponseEntity.ok(ApiResponse.success("파이프라인 중단 성공", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
}