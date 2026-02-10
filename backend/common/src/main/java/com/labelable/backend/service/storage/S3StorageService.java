package com.labelable.backend.service.storage;

import com.labelable.backend.config.StorageProperties;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

@Service
public class S3StorageService implements StorageService {

    private final StorageProperties properties;
    private final S3Client s3Client;

    public S3StorageService(StorageProperties properties) {
        this.properties = properties;
        this.s3Client = buildClient(properties);
    }

    @Override
    public String store(Long countryId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file is empty");
        }
        String originalName = StringUtils.hasText(file.getOriginalFilename()) ? file.getOriginalFilename() : "document";
        String key = buildObjectKey(countryId, originalName);
        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(properties.getBucket())
                            .key(key)
                            .contentType(file.getContentType())
                            .build(),
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize())
            );
            return key;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read upload", e);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to upload to S3", ex);
        }
    }

    @Override
    public StoredFile load(String path) {
        if (!StringUtils.hasText(path)) {
            throw new IllegalArgumentException("path is empty");
        }
        try {
            ResponseBytes<GetObjectResponse> response = s3Client.getObject(
                    GetObjectRequest.builder()
                            .bucket(properties.getBucket())
                            .key(path)
                            .build(),
                    software.amazon.awssdk.core.sync.ResponseTransformer.toBytes()
            );
            String contentType = response.response().contentType();
            return new StoredFile(response.asByteArray(), contentType);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to load from S3: " + path, ex);
        }
    }

    @Override
    public boolean exists(String path) {
        if (!StringUtils.hasText(path)) {
            return false;
        }
        try {
            s3Client.headObject(HeadObjectRequest.builder()
                    .bucket(properties.getBucket())
                    .key(path)
                    .build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (S3Exception e) {
            if (e.awsErrorDetails() != null && "NotFound".equalsIgnoreCase(e.awsErrorDetails().errorCode())) {
                return false;
            }
            throw new IllegalStateException("Failed to check object existence in S3: " + path, e);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to check object existence in S3: " + path, ex);
        }
    }

    private String buildObjectKey(Long countryId, String originalName) {
        String sanitized = originalName.replaceAll("\\s+", "_");
        String prefix = properties.getPrefix() == null ? "" : properties.getPrefix();
        if (StringUtils.hasText(prefix) && !prefix.endsWith("/")) {
            prefix = prefix + "/";
        }
        return prefix + countryId + "/" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID() + "-" + sanitized;
    }

    private S3Client buildClient(StorageProperties props) {
        if (!StringUtils.hasText(props.getAccessKey()) || !StringUtils.hasText(props.getSecretKey())) {
            throw new IllegalStateException("S3 accessKey/secretKey must be configured");
        }
        if (!StringUtils.hasText(props.getRegion())) {
            throw new IllegalStateException("S3 region must be configured");
        }
        return S3Client.builder()
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(props.getAccessKey(), props.getSecretKey())
                ))
                .region(Region.of(props.getRegion()))
                .build();
    }
}
