package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.dto.ReportDTO;
import com.labelable.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "보고서 API", description = "최종 보고서 생성 및 다운로드 관련 API")
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class ReportController {

    private final ReportService reportService;

    @Operation(summary = "최종 보고서 생성", 
               description = "파이프라인 분석 결과를 기반으로 최종 보고서를 생성합니다. " +
                           "프로젝트 ID, 보고서 타입(FINAL), 파이프라인 ID가 필요합니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "200", 
                description = "보고서 생성 완료"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "400", 
                description = "잘못된 요청 또는 파이프라인 미완료"
            )
    })
    @PostMapping
    public ResponseEntity<ApiResponse<ReportDTO.Response>> createReport(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                description = "보고서 생성 요청 (projectId, reportType: FINAL, pipelineId)"
            )
            @RequestBody ReportDTO.CreateRequest request,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            ReportDTO.Response response = reportService.createReport(email, request);
            return ResponseEntity.ok(ApiResponse.success("보고서 생성 완료", response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "보고서 목록 조회", 
               description = "사용자의 모든 보고서 목록을 조회합니다. " +
                           "각 보고서의 제목, 생성일, 파일 정보를 확인할 수 있습니다.")
    @GetMapping
    public ResponseEntity<ApiResponse<ReportDTO.ListResponse>> getReports(
            @Parameter(description = "보고서 타입 필터 (선택사항)", example = "FINAL")
            @RequestParam(required = false) String reportType,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            ReportDTO.ListResponse response = reportService.getUserReports(email, reportType);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "보고서 상세 조회", 
               description = "특정 보고서의 상세 정보를 조회합니다.")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ReportDTO.Response>> getReport(
            @Parameter(description = "보고서 ID", required = true, example = "1")
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            ReportDTO.Response response = reportService.getReport(id, email);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "최종 보고서 PDF 다운로드", 
               description = "생성된 최종 보고서를 PDF 파일로 다운로드합니다. " +
                           "브라우저에서 파일 다운로드가 시작됩니다. " +
                           "정합본과 최종본 모두 이 엔드포인트를 통해 다운로드할 수 있습니다.")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "200", 
                description = "PDF 파일 다운로드 성공",
                content = @Content(
                    mediaType = "application/pdf",
                    schema = @Schema(type = "string", format = "binary")
                )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "404", 
                description = "보고서를 찾을 수 없음"
            )
    })
    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> downloadReport(
            @Parameter(description = "보고서 ID", required = true, example = "1") 
            @PathVariable Long id,

            @Parameter(description = "다운로드 형식", example = "PDF", 
                      schema = @Schema(allowableValues = {"PDF", "EXCEL"})) 
            @RequestParam(defaultValue = "PDF") String format,

            Authentication authentication) {
        try {
            String email = authentication.getName();

            // 서비스에서 PDF 파일 생성 및 Resource 반환
            Resource fileResource = reportService.downloadReport(id, email, format);

            String contentType;
            String filename;

            if ("EXCEL".equalsIgnoreCase(format)) {
                contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                filename = "report-" + id + ".xlsx";
            } else {
                contentType = "application/pdf";
                filename = "report-" + id + ".pdf";
            }

            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(contentType))
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + filename + "\"")
                    .body(fileResource);

        } catch (Exception e) {
            return ResponseEntity.badRequest().build();
        }
    }

    @Operation(summary = "보고서 삭제", 
               description = "특정 보고서를 삭제합니다. 삭제된 보고서는 복구할 수 없습니다.")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteReport(
            @Parameter(description = "삭제할 보고서 ID", required = true, example = "1")
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            reportService.deleteReport(id, email);
            return ResponseEntity.ok(ApiResponse.success("보고서 삭제 완료", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "보고서 상태 조회", 
               description = "보고서 생성 진행 상태를 조회합니다. " +
                           "상태: PENDING(대기중), PROCESSING(처리중), COMPLETED(완료), FAILED(실패)")
    @GetMapping("/{id}/status")
    public ResponseEntity<ApiResponse<ReportDTO.StatusResponse>> getReportStatus(
            @Parameter(description = "보고서 ID", required = true, example = "1")
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            ReportDTO.StatusResponse response = reportService.getReportStatus(id, email);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }
}