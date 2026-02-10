package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.dto.ProjectDTO;
import com.labelable.service.ProjectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;

import java.util.Map;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "리뷰 API", description = "프로젝트 생성, 파일 업로드 및 데이터 검토 관련 API")
@RestController
@RequestMapping("/api/review")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
@SecurityRequirement(name = "Bearer Authentication")
public class ReviewController {

    private final ProjectService projectService;

    @Operation(summary = "프로젝트 생성 및 파일 업로드", 
               description = "새로운 프로젝트를 생성하고 라벨 문서 파일을 업로드합니다. " +
                           "업로드 후 자동으로 파이프라인이 실행되어 데이터 분석이 시작됩니다. " +
                           "지원 형식: CSV, Excel (.xlsx, .xls)")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "200", 
                description = "프로젝트 생성 및 업로드 성공"
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                responseCode = "400", 
                description = "잘못된 파일 형식 또는 필수 파라미터 누락"
            )
    })
    @PostMapping("/upload")
    public ResponseEntity<ApiResponse<ProjectDTO.Response>> uploadFile(
            @Parameter(description = "프로젝트 제목") 
            @RequestParam("title") String title,

            @Parameter(description = "수출 대상 국가") 
            @RequestParam("country") String country,

            // ✅ 다중 파일 업로드 지원
            @Parameter(description = "업로드할 라벨 데이터 파일들 (PPTX/DOCX/XLSX)") 
            @RequestParam("files") List<MultipartFile> files,

            Authentication authentication) {
        try {
            String email = authentication.getName();
            
            // ✅ 파일 타입 검증
            for (MultipartFile file : files) {
                String filename = file.getOriginalFilename();
                if (filename == null || 
                    (!filename.endsWith(".pptx") && 
                    !filename.endsWith(".docx") && 
                    !filename.endsWith(".xlsx"))) {
                    return ResponseEntity.badRequest()
                        .body(ApiResponse.error("지원하지 않는 파일 형식입니다: " + filename));
                }
            }
            
            ProjectDTO.CreateRequest request = ProjectDTO.CreateRequest.builder()
                    .title(title)
                    .country(country)
                    .build();

            // ✅ 다중 파일 처리
            ProjectDTO.Response response = projectService.createProjectWithMultipleFiles(
                email, request, files);
                
            return ResponseEntity.ok(ApiResponse.success("프로젝트 생성 성공", response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "프로젝트 목록 조회", 
               description = "현재 사용자가 생성한 모든 프로젝트 목록을 조회합니다.")
    @GetMapping
    public ResponseEntity<ApiResponse<ProjectDTO.ListResponse>> getProjects(
            Authentication authentication) {
        try {
            String email = authentication.getName();
            ProjectDTO.ListResponse response = projectService.getUserProjects(email);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "프로젝트 상세 조회", 
               description = "특정 프로젝트의 상세 정보를 조회합니다.")
    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ProjectDTO.Response>> getProject(
            @Parameter(description = "프로젝트 ID", required = true, example = "1") 
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            ProjectDTO.Response response = projectService.getProject(id, email);
            return ResponseEntity.ok(ApiResponse.success(response));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "프로젝트 삭제", 
               description = "프로젝트와 관련된 모든 데이터를 삭제합니다.")
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteProject(
            @Parameter(description = "삭제할 프로젝트 ID", required = true, example = "1") 
            @PathVariable Long id,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            projectService.deleteProject(id, email);
            return ResponseEntity.ok(ApiResponse.success("프로젝트 삭제 성공", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    @Operation(summary = "프로젝트에 정합 보고서 PDF 경로 저장", 
           description = "Review 페이지에서 수락 시 정합 보고서 PDF의 S3 경로를 프로젝트에 저장합니다.")
    @PatchMapping("/{id}/pdf-path")
    public ResponseEntity<ApiResponse<Void>> updatePdfPath(
            @Parameter(description = "프로젝트 ID", required = true, example = "1")
            @PathVariable Long id,
            @RequestBody Map<String, String> request,
            Authentication authentication) {
        try {
            String email = authentication.getName();
            String pdfPath = request.get("pdfPath");
            
            if (pdfPath == null || pdfPath.isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(ApiResponse.error("pdfPath가 필요합니다."));
            }
            
            
            projectService.updatePdfPath(id, email, pdfPath);
            
            return ResponseEntity.ok(ApiResponse.success("PDF 경로 저장 완료", null));
            
        } catch (Exception e) {
            return ResponseEntity.badRequest()
                .body(ApiResponse.error(e.getMessage()));
        }
    }
}