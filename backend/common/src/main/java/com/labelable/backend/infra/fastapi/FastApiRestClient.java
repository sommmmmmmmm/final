package com.labelable.backend.infra.fastapi;

import com.labelable.backend.dto.fastapi.CollectionStatsResponse;
import com.labelable.backend.dto.fastapi.DocumentUploadResponse;
import com.labelable.backend.dto.fastapi.FastApiHealthResponse;
import com.labelable.backend.dto.fastapi.RegulationSearchResponse;
import com.labelable.backend.dto.fastapi.VectorSearchResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;

@Service
public class FastApiRestClient implements FastApiClient {

    private final RestClient restClient;

    public FastApiRestClient(@Qualifier("fastApiWebClient") RestClient fastApiRestClient) {
        this.restClient = fastApiRestClient;
    }

    @Override
    public RegulationSearchResponse searchRegulations(String country,
                                                      Integer maxResults,
                                                      String searchDepth,
                                                      Boolean useLlmOptimization) {
        try {
            return restClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/search/regulations")
                                .queryParam("country", country);
                        if (maxResults != null) {
                            builder.queryParam("max_results", maxResults);
                        }
                        if (StringUtils.hasText(searchDepth)) {
                            builder.queryParam("search_depth", searchDepth);
                        }
                        if (useLlmOptimization != null) {
                            builder.queryParam("use_llm_optimization", useLlmOptimization);
                        }
                        return builder.build();
                    })
                    .retrieve()
                    .body(RegulationSearchResponse.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FastAPI regulation search failed", ex);
        }
    }

    @Override
    public DocumentUploadResponse uploadDocuments(String countryCode, List<MultipartFile> files) {
        try {
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            for (MultipartFile file : files) {
                if (file == null || file.isEmpty()) {
                    continue;
                }
                body.add("files", toPartEntity(file));
            }
            if (body.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "files are required");
            }
            return restClient.post()
                    .uri("/api/v1/documents/{countryCode}", countryCode)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(DocumentUploadResponse.class);
        } catch (RestClientResponseException ex) {
            String responseBody = ex.getResponseBodyAsString();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "FastAPI document upload failed: status=%s body=%s".formatted(ex.getStatusCode(), responseBody),
                    ex
            );
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FastAPI document upload failed", ex);
        }
    }

    @Override
    public VectorSearchResponse searchKnowledgeBase(String countryCode, String query, Integer topK, Boolean withAnswer) {
        try {
            return restClient.get()
                    .uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/kb/search/{countryCode}")
                                .queryParam("q", query);
                        if (topK != null) {
                            builder.queryParam("top_k", topK);
                        }
                        if (withAnswer != null) {
                            builder.queryParam("with_answer", withAnswer);
                        }
                        return builder.build(countryCode);
                    })
                    .retrieve()
                    .body(VectorSearchResponse.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FastAPI KB search failed", ex);
        }
    }

    @Override
    public CollectionStatsResponse getCollectionStats() {
        try {
            return restClient.get()
                    .uri("/api/v1/kb/stats")
                    .retrieve()
                    .body(CollectionStatsResponse.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FastAPI KB stats failed", ex);
        }
    }

    @Override
    public FastApiHealthResponse health() {
        try {
            return restClient.get()
                    .uri("/health")
                    .retrieve()
                    .body(FastApiHealthResponse.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FastAPI health check failed", ex);
        }
    }

    private MediaType resolveContentType(MultipartFile file) {
        if (file == null || !StringUtils.hasText(file.getContentType())) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        return MediaType.parseMediaType(file.getContentType());
    }

    private String resolveFilename(MultipartFile file) {
        if (file == null) {
            return "file";
        }
        if (StringUtils.hasText(file.getOriginalFilename())) {
            return file.getOriginalFilename();
        }
        if (StringUtils.hasText(file.getName())) {
            return file.getName();
        }
        return "file";
    }

    private HttpEntity<InputStreamResource> toPartEntity(MultipartFile file) {
        try {
            HttpHeaders partHeaders = new HttpHeaders();
            partHeaders.setContentDisposition(ContentDisposition.builder("form-data")
                    .name("files")
                    .filename(resolveFilename(file))
                    .build());
            partHeaders.setContentType(resolveContentType(file));
            InputStreamResource resource = new InputStreamResource(file.getInputStream()) {
                @Override
                public String getFilename() {
                    return resolveFilename(file);
                }

                @Override
                public long contentLength() throws IOException {
                    return file.getSize();
                }
            };
            return new HttpEntity<>(resource, partHeaders);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failed to read upload file", ex);
        }
    }
}
