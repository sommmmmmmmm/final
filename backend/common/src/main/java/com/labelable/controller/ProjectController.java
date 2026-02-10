package com.labelable.controller;

import com.labelable.dto.ApiResponse;
import com.labelable.dto.ProjectDTO;
import com.labelable.entity.Project;
import com.labelable.repository.ProjectRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "프로젝트 API")
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearer-jwt")
public class ProjectController {

    private final ProjectRepository projectRepository;

    @Operation(summary = "프로젝트 상세 조회")
    @GetMapping("/{projectId}")
    public ResponseEntity<ApiResponse<ProjectDTO.Response>> getProject(  // ✅ DTO로 변경
            @PathVariable Long projectId,
            Authentication authentication) {
        try {
            log.info("프로젝트 조회: projectId={}", projectId);
            
            Project project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다: " + projectId));
            
            log.info("프로젝트 조회 성공: {}, filePath={}", project.getTitle(), project.getFilePath());
            
            // ✅ Entity를 DTO로 변환
            ProjectDTO.Response response = ProjectDTO.Response.builder()
                    .id(project.getId())
                    .title(project.getTitle())
                    .country(project.getCountry())
                    .status(project.getStatus())
                    .fileType(project.getFileType())
                    .originalFileName(project.getOriginalFileName())
                    .filePath(project.getFilePath())
                    .createdAt(project.getCreatedAt())
                    .userId(project.getUser() != null ? project.getUser().getId() : null)  // ✅ User는 ID만
                    .build();
            
            return ResponseEntity.ok(ApiResponse.success("프로젝트 조회 성공", response));
        } catch (Exception e) {
            log.error("프로젝트 조회 실패: projectId={}", projectId, e);
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(e.getMessage()));
        }
    }
}