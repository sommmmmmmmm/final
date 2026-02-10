package com.labelable.service;

import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.PutObjectRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;

@Slf4j
@Service
@RequiredArgsConstructor
public class S3Service {

    private final AmazonS3 amazonS3;

    // ✅ 기존 설정 경로로 수정 (cloud.aws.s3.bucket → aws.s3.bucket)
    @Value("${aws.s3.bucket}")
    private String bucketName;

    /**
     * S3 URI에서 Key 추출
     * 예: s3://bucket-name/path/to/file.pdf → path/to/file.pdf
     */
    public String extractKeyFromS3Uri(String s3Uri) {
        if (s3Uri == null || !s3Uri.startsWith("s3://")) {
            throw new IllegalArgumentException("유효하지 않은 S3 URI: " + s3Uri);
        }

        // s3://bucket-name/key 형식에서 key 추출
        String withoutProtocol = s3Uri.substring(5); // "s3://" 제거
        int firstSlash = withoutProtocol.indexOf('/');

        if (firstSlash == -1) {
            throw new IllegalArgumentException("S3 URI에 키가 없습니다: " + s3Uri);
        }

        return withoutProtocol.substring(firstSlash + 1);
    }

    /**
     * Presigned URL 생성 (다운로드용)
     * 
     * @param key S3 객체 키
     * @param expirationHours 유효 시간 (시간)
     * @return Presigned URL
     */
    public String generatePresignedUrl(String key, int expirationHours) {
        try {
            Date expiration = new Date(System.currentTimeMillis() + 
                    Duration.ofHours(expirationHours).toMillis());

            URL url = amazonS3.generatePresignedUrl(bucketName, key, expiration);
            log.info("Presigned URL 생성 완료: key={}, expiration={}시간", key, expirationHours);
            return url.toString();

        } catch (Exception e) {
            log.error("Presigned URL 생성 실패: key={}", key, e);
            throw new RuntimeException("Presigned URL 생성 실패: " + e.getMessage(), e);
        }
    }

    /**
     * JSON 문자열을 S3에 업로드
     * 
     * @param key S3 저장 경로 (예: canonical-data/project-1/canonical_20231201.json)
     * @param jsonContent JSON 문자열
     * @return S3 키
     */
    public String uploadJsonFile(String key, String jsonContent) {
        try {
            byte[] contentBytes = jsonContent.getBytes(StandardCharsets.UTF_8);
            InputStream inputStream = new ByteArrayInputStream(contentBytes);

            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(contentBytes.length);
            metadata.setContentType("application/json");
            metadata.setContentEncoding("UTF-8");

            PutObjectRequest putRequest = new PutObjectRequest(
                    bucketName,
                    key,
                    inputStream,
                    metadata
            );

            amazonS3.putObject(putRequest);
            log.info("JSON 파일 S3 업로드 완료: bucket={}, key={}, size={} bytes", 
                    bucketName, key, contentBytes.length);

            return key;

        } catch (Exception e) {
            log.error("JSON 파일 S3 업로드 실패: key={}", key, e);
            throw new RuntimeException("JSON 파일 S3 업로드 실패: " + e.getMessage(), e);
        }
    }

    /**
     * 파일 업로드 (범용)
     * 
     * @param key S3 저장 경로
     * @param inputStream 파일 스트림
     * @param contentType MIME 타입
     * @param contentLength 파일 크기
     * @return S3 키
     */
    public String uploadFile(String key, InputStream inputStream, String contentType, long contentLength) {
        try {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentLength(contentLength);
            metadata.setContentType(contentType);

            PutObjectRequest putRequest = new PutObjectRequest(
                    bucketName,
                    key,
                    inputStream,
                    metadata
            );

            amazonS3.putObject(putRequest);
            log.info("파일 S3 업로드 완료: bucket={}, key={}, size={} bytes", 
                    bucketName, key, contentLength);

            return key;

        } catch (Exception e) {
            log.error("파일 S3 업로드 실패: key={}", key, e);
            throw new RuntimeException("파일 S3 업로드 실패: " + e.getMessage(), e);
        }
    }

    /**
     * S3 객체 존재 여부 확인
     */
    public boolean exists(String key) {
        try {
            return amazonS3.doesObjectExist(bucketName, key);
        } catch (Exception e) {
            log.error("S3 객체 존재 확인 실패: key={}", key, e);
            return false;
        }
    }

    /**
     * S3 객체 삭제
     */
    public void deleteFile(String key) {
        try {
            amazonS3.deleteObject(bucketName, key);
            log.info("S3 파일 삭제 완료: key={}", key);
        } catch (Exception e) {
            log.error("S3 파일 삭제 실패: key={}", key, e);
            throw new RuntimeException("S3 파일 삭제 실패: " + e.getMessage(), e);
        }
    }

    /**
     * S3 전체 URI 생성
     */
    public String getS3Uri(String key) {
        return String.format("s3://%s/%s", bucketName, key);
    }

    /**
     * S3 HTTP URL 생성 (공개 버킷용)
     */
    public String getPublicUrl(String key) {
        return String.format("https://%s.s3.amazonaws.com/%s", bucketName, key);
    }

    /**
     * 버킷명 조회 (디버깅용)
     */
    public String getBucketName() {
        return bucketName;
    }
}