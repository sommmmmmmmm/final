package com.labelable.service;

import com.labelable.dto.ProjectDTO;
import com.labelable.entity.Project;
import com.labelable.entity.User;
import com.labelable.repository.ProjectRepository;
import com.labelable.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final FileStorageService fileStorageService;

    @Value("${file.upload-dir:uploads}")
    private String uploadDir;

    // ✅ 타임아웃 추가 + 로그 강화
    @Transactional(timeout = 30)
    public ProjectDTO.Response createProject(String email, ProjectDTO.CreateRequest request, MultipartFile file) {
        log.info("uploadDir 설정 값: {}", uploadDir);
        
        if (uploadDir == null || uploadDir.isEmpty()) {
            uploadDir = "uploads";
            log.warn("uploadDir이 설정되지 않아 기본값 'uploads' 사용");
        }
        try {
            log.info("===== 프로젝트 생성 시작 =====");
            log.info("Email: {}, Title: {}, Country: {}", email, request.getTitle(), request.getCountry());
            
            // 1. 사용자 조회
            log.debug("사용자 조회 중: {}", email);
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + email));
            log.info("✅ 사용자 조회 완료: id={}, username={}", user.getId(), user.getUsername());

            // 2. 파일 타입 검증
            String fileType = null;
            String originalFileName = null;
            if (file != null && !file.isEmpty()) {
                originalFileName = file.getOriginalFilename();
                fileType = determineFileType(originalFileName);
                log.info("파일 정보: name={}, type={}, size={}KB", 
                        originalFileName, fileType, file.getSize() / 1024);
                validateFileType(fileType);
            } else {
                log.warn("⚠️ 파일이 비어있거나 null입니다");
            }

            // 3. 프로젝트 생성
            log.debug("프로젝트 엔티티 생성 중...");
            Project project = Project.builder()
                    .title(request.getTitle())
                    .country(request.getCountry())
                    .status("PROCESSING")
                    .fileType(fileType)
                    .originalFileName(originalFileName)
                    .user(user)
                    .createdAt(LocalDateTime.now())
                    .build();

            log.debug("프로젝트 저장 중...");
            Project savedProject = projectRepository.save(project);
            log.info("✅ 프로젝트 저장 완료: id={}", savedProject.getId());

            // 4. 파일 업로드 처리
            if (file != null && !file.isEmpty()) {
                log.info("파일 업로드 시작: projectId={}", savedProject.getId());
                try {
                    String storedFilePath = fileStorageService.storeFile(file, savedProject.getId());
                    log.info("✅ 파일 업로드 완료: {}", storedFilePath);
                    
                    savedProject.setFilePath(storedFilePath);
                    projectRepository.save(savedProject);
                    log.info("✅ 파일 경로 저장 완료");
                } catch (Exception e) {
                    log.error("❌ 파일 업로드 실패", e);
                    throw new RuntimeException("파일 업로드 실패: " + e.getMessage(), e);
                }
            }

            log.info("===== 프로젝트 생성 완료: id={} =====", savedProject.getId());
            return convertToDTO(savedProject);
            
        } catch (Exception e) {
            log.error("❌ 프로젝트 생성 중 에러 발생", e);
            throw new RuntimeException("프로젝트 생성 실패: " + e.getMessage(), e);
        }
    }

    private String determineFileType(String filename) {
        if (filename == null) return null;
        
        String lowerCaseFilename = filename.toLowerCase();
        if (lowerCaseFilename.endsWith(".xlsx") || lowerCaseFilename.endsWith(".xls")) {
            return "EXCEL";
        } else if (lowerCaseFilename.endsWith(".pdf")) {
            return "PDF";
        } else if (lowerCaseFilename.endsWith(".pptx") || lowerCaseFilename.endsWith(".ppt")) {
            return "PPT";
        } else if (lowerCaseFilename.endsWith(".docx") || lowerCaseFilename.endsWith(".doc")) {
            return "DOC";
        } else if (lowerCaseFilename.endsWith(".csv")) {
            return "CSV";
        }
        return "UNKNOWN";
    }

    private void validateFileType(String fileType) {
        if (fileType == null || fileType.equals("UNKNOWN")) {
            throw new RuntimeException("지원하지 않는 파일 형식입니다. (지원 형식: Excel, PDF, PPT, Word, CSV)");
        }
    }

    // ✅ readOnly + 타임아웃 추가
    @Transactional(readOnly = true, timeout = 10)
    public ProjectDTO.ListResponse getUserProjects(String email) {
        try {
            log.info("===== 사용자 프로젝트 목록 조회: email={} =====", email);
            
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + email));

            List<Project> projects = projectRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
            log.info("✅ 프로젝트 {}개 조회 완료", projects.size());

            List<ProjectDTO.Response> projectDTOs = projects.stream()
                    .map(this::convertToDTO)
                    .collect(Collectors.toList());

            return ProjectDTO.ListResponse.builder()
                    .projects(projectDTOs)
                    .totalCount(projectDTOs.size())
                    .build();
                    
        } catch (Exception e) {
            log.error("❌ 프로젝트 목록 조회 실패", e);
            throw new RuntimeException("프로젝트 목록 조회 실패: " + e.getMessage(), e);
        }
    }

    // ✅ readOnly + 타임아웃 추가
    @Transactional(readOnly = true, timeout = 10)
    public ProjectDTO.Response getProject(Long projectId, String email) {
        try {
            log.info("===== 프로젝트 조회: projectId={}, email={} =====", projectId, email);
            
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + email));

            Project project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다: " + projectId));

            if (!project.getUser().getId().equals(user.getId())) {
                log.warn("⚠️ 접근 권한 없음: userId={}, projectUserId={}", 
                        user.getId(), project.getUser().getId());
                throw new RuntimeException("접근 권한이 없습니다.");
            }

            log.info("✅ 프로젝트 조회 완료: id={}, title={}", project.getId(), project.getTitle());
            return convertToDTO(project);
            
        } catch (Exception e) {
            log.error("❌ 프로젝트 조회 실패", e);
            throw new RuntimeException("프로젝트 조회 실패: " + e.getMessage(), e);
        }
    }

    // ✅ 타임아웃 추가
    @Transactional(timeout = 20)
    public void deleteProject(Long projectId, String email) {
        try {
            log.info("===== 프로젝트 삭제: projectId={}, email={} =====", projectId, email);
            
            User user = userRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + email));

            Project project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다: " + projectId));

            if (!project.getUser().getId().equals(user.getId())) {
                log.warn("⚠️ 삭제 권한 없음: userId={}, projectUserId={}", 
                        user.getId(), project.getUser().getId());
                throw new RuntimeException("접근 권한이 없습니다.");
            }

            // 파일도 삭제
            if (project.getFilePath() != null) {
                log.info("파일 삭제 중: {}", project.getFilePath());
                try {
                    fileStorageService.deleteFile(project.getFilePath());
                    log.info("✅ 파일 삭제 완료");
                } catch (Exception e) {
                    log.error("❌ 파일 삭제 실패 (계속 진행)", e);
                }
            }

            projectRepository.delete(project);
            log.info("✅ 프로젝트 삭제 완료: id={}", projectId);
            
        } catch (Exception e) {
            log.error("❌ 프로젝트 삭제 실패", e);
            throw new RuntimeException("프로젝트 삭제 실패: " + e.getMessage(), e);
        }
    }

    private ProjectDTO.Response convertToDTO(Project project) {
        return ProjectDTO.Response.builder()
                .id(project.getId())
                .title(project.getTitle())
                .country(project.getCountry())
                .status(project.getStatus())
                .fileType(project.getFileType())
                .originalFileName(project.getOriginalFileName())
                .filePath(project.getFilePath())
                .createdAt(project.getCreatedAt())
                .userId(project.getUser().getId())
                .mergePdfPath(project.getMergePdfPath())
                .finalPdfPath(project.getFinalPdfPath())
                .build();
    }

    @Transactional  
    public void updatePdfPath(Long projectId, String email, String pdfPath) {
        log.info("프로젝트 PDF 경로 업데이트: projectId={}, pdfPath={}", projectId, pdfPath);
        
        // ✅ 사용자 조회 추가
        User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + email));
        
        Project project = projectRepository.findById(projectId)
            .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다: " + projectId));
        
        // ✅ User 객체 직접 비교 (Lazy Loading 문제 해결)
        if (!project.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("권한이 없습니다.");
        }
        
        // PDF 경로 저장
        project.setMergePdfPath(pdfPath);
        projectRepository.save(project);
        
        log.info("✅ 프로젝트 PDF 경로 업데이트 완료");
    }

    /**
     * ✅ 다중 파일 프로젝트 생성
     * PPTX, DOCX, XLSX 등 여러 파일을 동시에 업로드하여 프로젝트 생성
     */
    @Transactional(timeout = 60)
    public ProjectDTO.Response createProjectWithMultipleFiles(
            String email, 
            ProjectDTO.CreateRequest request, 
            List<MultipartFile> files) {
        
        log.info("=== 다중 파일 프로젝트 생성: files={} ===", files.size());
        log.info("uploadDir: {}", uploadDir);
        
        // ✅ uploadDir 확인 및 기본값 설정
        String actualUploadDir = (uploadDir != null && !uploadDir.isEmpty()) ? uploadDir : "uploads";
        log.info("실제 사용할 uploadDir: {}", actualUploadDir);
        
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + email));

        // 1. 프로젝트 생성
        Project project = Project.builder()
                .user(user)
                .title(request.getTitle())
                .country(request.getCountry())
                .status("PENDING")
                .createdAt(LocalDateTime.now())
                .build();
        
        projectRepository.save(project);
        log.info("✅ 프로젝트 생성: id={}", project.getId());

        // 2. ✅ 각 파일을 업로드하고 경로 수집
        List<String> uploadedFilePaths = new ArrayList<>();
        StringBuilder filePathsBuilder = new StringBuilder();
        StringBuilder fileNamesBuilder = new StringBuilder();
        
        for (MultipartFile file : files) {
            try {
                String originalFilename = file.getOriginalFilename();
                log.info("파일 처리 중: {}", originalFilename);
                
                String fileExtension = originalFilename.substring(originalFilename.lastIndexOf("."));
                String timestamp = String.valueOf(System.currentTimeMillis());
                String storedFilename = timestamp + "_" + originalFilename;
                
                // ✅ 절대 경로로 변환 (Tomcat 상대 경로 문제 해결)
                File uploadDirFile = new File(actualUploadDir);
                if (!uploadDirFile.isAbsolute()) {
                    // 상대 경로인 경우 현재 작업 디렉토리 기준으로 절대 경로 변환
                    uploadDirFile = new File(System.getProperty("user.dir"), actualUploadDir);
                }
                
                String uploadPath = uploadDirFile.getAbsolutePath() + File.separator + project.getId() + File.separator;
                File directory = new File(uploadPath);
                
                log.info("디렉토리 생성: {}", directory.getAbsolutePath());
                
                if (!directory.exists()) {
                    boolean created = directory.mkdirs();
                    log.info("디렉토리 생성 결과: {}", created);
                    
                    if (!created) {
                        throw new RuntimeException("디렉토리 생성 실패: " + directory.getAbsolutePath());
                    }
                }
                
                // ✅ 파일 저장 (절대 경로 사용)
                String filePath = uploadPath + storedFilename;
                File destFile = new File(filePath);
                
                log.info("파일 저장 경로: {}", destFile.getAbsolutePath());
                
                // ✅ 절대 경로로 명시적 저장
                try (var inputStream = file.getInputStream();
                     var outputStream = new java.io.FileOutputStream(destFile)) {
                    inputStream.transferTo(outputStream);
                }
                
                uploadedFilePaths.add(filePath);
                
                // 경로 문자열 구성 (콤마로 구분)
                if (filePathsBuilder.length() > 0) {
                    filePathsBuilder.append(",");
                }
                filePathsBuilder.append(filePath);
                
                // 파일명 문자열 구성 (콤마로 구분)
                if (fileNamesBuilder.length() > 0) {
                    fileNamesBuilder.append(",");
                }
                fileNamesBuilder.append(originalFilename);
                
                log.info("✅ 파일 저장 완료: {}", filePath);
                
            } catch (IOException e) {
                log.error("파일 업로드 실패: {}", file.getOriginalFilename(), e);
                throw new RuntimeException("파일 업로드 실패: " + file.getOriginalFilename(), e);
            }
        }
        
        // 3. ✅ 프로젝트에 모든 파일 경로 저장 (콤마로 구분)
        project.setFilePath(filePathsBuilder.toString());
        project.setOriginalFileName(fileNamesBuilder.toString());
        project.setFileType("MULTIPLE");
        projectRepository.save(project);
        
        log.info("✅ 총 {}개 파일 업로드 완료", uploadedFilePaths.size());
        log.info("저장된 파일 경로들: {}", filePathsBuilder.toString());

        return convertToDTO(project);
    }
}