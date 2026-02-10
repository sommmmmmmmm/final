package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.service.fastapi.FastAPIReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@Tag(name = "LabelJob Report API", description = "FastAPI LabelJob 보고서/진단 프록시")
@RestController
@RequestMapping("/api/label-jobs")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class LabelJobReportController {

    private final FastAPIReportService fastAPIReportService;

    @Operation(summary = "LabelJob 조회")
    @GetMapping("/{jobId}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getLabelJob(
            @Parameter(description = "LabelJob ID", required = true) @PathVariable String jobId,
            Authentication authentication
    ) {
        Map<String, Object> result = fastAPIReportService.getLabelJob(jobId);
        return ResponseEntity.ok(ApiResponse.success("LabelJob 조회 성공", result));
    }

    @Operation(summary = "JSON 보고서 생성")
    @PostMapping("/{jobId}/report")
    public ResponseEntity<ApiResponse<Map<String, Object>>> generateReport(
            @Parameter(description = "LabelJob ID", required = true) @PathVariable String jobId,
            Authentication authentication
    ) {
        Map<String, Object> result = fastAPIReportService.generateFinalReport(jobId);
        return ResponseEntity.ok(ApiResponse.success("보고서 생성 완료", result));
    }

    @Operation(summary = "PDF 보고서 다운로드")
    @GetMapping("/{jobId}/report/pdf")
    public ResponseEntity<byte[]> downloadReportPdf(
            @Parameter(description = "LabelJob ID", required = true) @PathVariable String jobId,
            Authentication authentication
    ) {
        byte[] pdfBytes = fastAPIReportService.generatePdfReport(jobId);
        String filename = "label_report_" + jobId + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(pdfBytes);
    }
}
