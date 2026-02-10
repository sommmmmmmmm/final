package com.labelable.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Service
public class FileStorageService {

    @Value("${file.upload-dir:uploads}")
    private String uploadDir;

    // 지원하는 파일 확장자 목록
    private static final List<String> ALLOWED_EXTENSIONS = Arrays.asList(
        "csv", "xlsx", "xls", 
        "ppt", "pptx",
        "doc", "docx",
        "pdf"
    );
    
    /**
     * 절대 경로로 변환
     */
    private Path getAbsoluteUploadDir() {
        File dir = new File(uploadDir);
        if (!dir.isAbsolute()) {
            dir = new File(System.getProperty("user.dir"), uploadDir);
        }
        Path path = dir.toPath().toAbsolutePath().normalize();
        log.debug("Upload directory: {}", path);
        return path;
    }
    
    /**
     * 파일 확장자 검증
     */
    private void validateFileExtension(String filename) {
        if (filename == null || filename.isEmpty()) {
            throw new RuntimeException("파일명이 비어있습니다.");
        }

        String extension = getFileExtension(filename).toLowerCase();
        
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new RuntimeException(
                String.format("지원하지 않는 파일 형식입니다. 허용된 형식: %s (현재: .%s)", 
                    ALLOWED_EXTENSIONS, extension)
            );
        }
    }

    /**
     * 파일 확장자 추출
     */
    private String getFileExtension(String filename) {
        int lastDotIndex = filename.lastIndexOf('.');
        if (lastDotIndex == -1) {
            return "";
        }
        return filename.substring(lastDotIndex + 1);
    }

    /**
     * 단일 파일 저장 (프로젝트 생성 시)
     */
    public String storeFile(MultipartFile file, Long projectId) {
        try {
            // 파일 검증
            if (file.isEmpty()) {
                throw new RuntimeException("빈 파일은 업로드할 수 없습니다.");
            }

            String originalFilename = file.getOriginalFilename();
            validateFileExtension(originalFilename);

            // 디렉토리 생성 (절대 경로 사용)
            Path uploadDirPath = getAbsoluteUploadDir();
            Path projectPath = uploadDirPath.resolve(projectId.toString());
            
            if (!Files.exists(projectPath)) {
                Files.createDirectories(projectPath);
                log.info("프로젝트 디렉토리 생성: {}", projectPath);
            }

            // 파일 저장 (타임스탬프 추가로 중복 방지)
            String filename = System.currentTimeMillis() + "_" + originalFilename;
            Path filePath = projectPath.resolve(filename);
            Files.copy(file.getInputStream(), filePath);
            
            // 절대 경로 반환 (FastAPI가 인식 가능)
            String absolutePath = filePath.toAbsolutePath().normalize().toString();
            log.info("파일 저장 완료: {}", absolutePath);
            return absolutePath;
            
        } catch (IOException e) {
            log.error("파일 저장 실패: {}", file.getOriginalFilename(), e);
            throw new RuntimeException("파일 저장 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    /**
     * 여러 파일 저장 (파이프라인 실행 시)
     */
    public List<String> saveFiles(Long projectId, List<MultipartFile> files) throws IOException {
        Path uploadDirPath = getAbsoluteUploadDir();
        Path projectPath = uploadDirPath.resolve(projectId.toString());
        
        if (!Files.exists(projectPath)) {
            Files.createDirectories(projectPath);
            log.info("프로젝트 디렉토리 생성: {}", projectPath);
        }

        List<String> savedPaths = new ArrayList<>();
        
        for (MultipartFile file : files) {
            // 파일 검증
            validateFileExtension(file.getOriginalFilename());

            String filename = System.currentTimeMillis() + "_" + file.getOriginalFilename();
            Path filePath = projectPath.resolve(filename);
            Files.copy(file.getInputStream(), filePath);
            
            // 절대 경로 추가
            String absolutePath = filePath.toAbsolutePath().normalize().toString();
            savedPaths.add(absolutePath);
            log.info("파일 저장 완료: {}", absolutePath);
        }

        return savedPaths;
    }

    /**
     * 프로젝트의 파일 경로 목록 조회 (FastAPI에 전달용)
     * 지원하는 파일만 필터링
     */
    public List<String> getProjectFilePaths(Long projectId) {
        List<String> filePaths = new ArrayList<>();
        Path uploadDirPath = getAbsoluteUploadDir();
        Path projectPath = uploadDirPath.resolve(projectId.toString());

        if (!Files.exists(projectPath)) {
            log.warn("프로젝트 디렉토리가 존재하지 않습니다: {}", projectPath);
            return filePaths;
        }

        try {
            Files.list(projectPath)
                .filter(Files::isRegularFile)
                .filter(path -> {
                    String filename = path.getFileName().toString();
                    String extension = getFileExtension(filename).toLowerCase();
                    return ALLOWED_EXTENSIONS.contains(extension);
                })
                .forEach(path -> {
                    // 절대 경로로 변환하여 추가
                    String absolutePath = path.toAbsolutePath().normalize().toString();
                    filePaths.add(absolutePath);
                });
            
            log.info("프로젝트 파일 경로 조회: {} 개 (지원 파일만)", filePaths.size());
            log.debug("파일 경로: {}", filePaths);
        } catch (IOException e) {
            log.error("파일 경로 조회 실패", e);
        }

        return filePaths;
    }

    /**
     * 프로젝트의 파일 목록 조회 (File 객체)
     */
    public List<File> getProjectFiles(Long projectId) {
        List<File> files = new ArrayList<>();
        Path uploadDirPath = getAbsoluteUploadDir();
        Path projectPath = uploadDirPath.resolve(projectId.toString());

        if (!Files.exists(projectPath)) {
            log.warn("프로젝트 디렉토리가 존재하지 않습니다: {}", projectPath);
            return files;
        }

        try {
            Files.list(projectPath)
                .filter(Files::isRegularFile)
                .filter(path -> {
                    String filename = path.getFileName().toString();
                    String extension = getFileExtension(filename).toLowerCase();
                    return ALLOWED_EXTENSIONS.contains(extension);
                })
                .forEach(path -> files.add(path.toFile()));
            
            log.info("프로젝트 파일 조회: {} 개", files.size());
        } catch (IOException e) {
            log.error("파일 조회 실패", e);
        }

        return files;
    }

    /**
     * 파일 삭제
     */
    public void deleteFile(String filePath) {
        try {
            Files.deleteIfExists(Paths.get(filePath));
            log.info("파일 삭제 완료: {}", filePath);
        } catch (IOException e) {
            log.error("파일 삭제 실패: {}", filePath, e);
        }
    }

    /**
     * 프로젝트의 모든 파일 삭제
     */
    public void deleteProjectFiles(Long projectId) {
        Path uploadDirPath = getAbsoluteUploadDir();
        Path projectPath = uploadDirPath.resolve(projectId.toString());
        
        if (!Files.exists(projectPath)) {
            return;
        }

        try {
            Files.list(projectPath)
                .forEach(path -> {
                    try {
                        Files.delete(path);
                    } catch (IOException e) {
                        log.error("파일 삭제 실패: {}", path, e);
                    }
                });
            
            Files.delete(projectPath);
            log.info("프로젝트 파일 전체 삭제 완료: {}", projectId);
        } catch (IOException e) {
            log.error("프로젝트 파일 삭제 실패: {}", projectId, e);
        }
    }
}