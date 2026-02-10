package com.labelable.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.labelable.backend.domain.country.Country;
import com.labelable.backend.domain.country.CountryRepository;
import com.labelable.backend.domain.document.RegulationDocumentRepository;
import com.labelable.backend.domain.document.RegulationDocumentStatus;
import com.labelable.backend.domain.document.TavilyDocumentRepository;
import com.labelable.backend.domain.kb.RegulationKbVersion;
import com.labelable.backend.domain.kb.RegulationKbVersionRepository;
import com.labelable.backend.dto.fastapi.CollectionStatsResponse;
import com.labelable.backend.dto.fastapi.DocumentUploadResponse;
import com.labelable.backend.dto.fastapi.KBGenerateResponse;
import com.labelable.backend.dto.fastapi.VectorSearchResponse;
import com.labelable.backend.dto.kb.KBGenerateRequestBody;
import com.labelable.backend.dto.kb.KBQueryResponse;
import com.labelable.backend.dto.kb.KBQuerySource;
import com.labelable.backend.dto.kb.KBVersionResponse;
import com.labelable.backend.infra.fastapi.FastApiClient;
import com.labelable.backend.service.storage.InMemoryMultipartFile;
import com.labelable.backend.service.storage.StorageService;
import com.labelable.backend.service.storage.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class KbService {

    private static final Logger log = LoggerFactory.getLogger(KbService.class);
    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final CountryRepository countryRepository;
    private final FastApiClient fastApiClient;
    private final RegulationKbVersionRepository kbVersionRepository;
    private final RegulationDocumentRepository regulationDocumentRepository;
    private final TavilyDocumentRepository tavilyDocumentRepository;
    private final StorageService storageService;
    private final ObjectMapper objectMapper;

    public KbService(CountryRepository countryRepository,
                     FastApiClient fastApiClient,
                     RegulationKbVersionRepository kbVersionRepository,
                     RegulationDocumentRepository regulationDocumentRepository,
                     TavilyDocumentRepository tavilyDocumentRepository,
                     StorageService storageService,
                     ObjectMapper objectMapper) {
        this.countryRepository = countryRepository;
        this.fastApiClient = fastApiClient;
        this.kbVersionRepository = kbVersionRepository;
        this.regulationDocumentRepository = regulationDocumentRepository;
        this.tavilyDocumentRepository = tavilyDocumentRepository;
        this.storageService = storageService;
        this.objectMapper = objectMapper;
    }

    /**
     * Proxy the FastAPI vector search endpoint for a given country.
     */
    public VectorSearchResponse search(Long countryId, String query, Integer topK) {
        if (!StringUtils.hasText(query)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "query is required");
        }
        Country country = countryRepository.findById(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));
        return fastApiClient.searchKnowledgeBase(country.getCode(), query, topK, null);
    }

    /**
     * Fetch collection statistics from FastAPI.
     */
    public CollectionStatsResponse stats() {
        return fastApiClient.getCollectionStats();
    }

    @Transactional
    public KBVersionResponse generate(Long countryId, KBGenerateRequestBody request) {
        Country country = countryRepository.findById(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));

        String countryCode = StringUtils.hasText(country.getCode())
                ? country.getCode().toUpperCase(Locale.ROOT)
                : country.getCode();

        List<MultipartFile> files = prepareFilesForFastApi(countryId, request);
        log.info("KB generation: sending {} files to FastAPI for country {}", files.size(), countryCode);
        // FastAPI 벡터 인덱싱 호출 (S3에서 내려받은 파일을 그대로 전달)
        DocumentUploadResponse uploadResponse = fastApiClient.uploadDocuments(countryCode, files);
        validateUploadResponse(countryCode, uploadResponse);

        CollectionStatsResponse stats = fetchStatsSafely();
        long uploadedDocs = regulationDocumentRepository.countByCountryIdAndStatus(countryId, RegulationDocumentStatus.UPLOADED);
        long totalRegDocs = regulationDocumentRepository.countByCountryId(countryId);
        long tavilyDocs = tavilyDocumentRepository.countByCountryId(countryId);
        Integer requestedCount = request != null ? request.documentCount() : null;

        ObjectNode kbPayload = objectMapper.createObjectNode();
        kbPayload.put("country_code", countryCode);
        kbPayload.put("generated_at", ISO_FORMATTER.format(LocalDateTime.now()));
        kbPayload.put("document_count", totalRegDocs);

        ObjectNode docsNode = kbPayload.putObject("documents");
        docsNode.put("total_regulation", totalRegDocs);
        docsNode.put("uploaded_regulation", uploadedDocs);
        docsNode.put("tavily", tavilyDocs);
        if (requestedCount != null) {
            docsNode.put("requested_document_count", requestedCount);
        }

        if (stats != null) {
            ObjectNode vectorNode = kbPayload.putObject("vector_db_info");
            if (stats.totalVectors() != null) {
                vectorNode.put("total_vectors", stats.totalVectors());
            }
            if (stats.totalDocuments() != null) {
                vectorNode.put("total_documents", stats.totalDocuments());
            }
            if (stats.collections() != null) {
                vectorNode.set("collections", objectMapper.valueToTree(stats.collections()));
            }
            kbPayload.set("vector_db", vectorNode);
        }

        kbPayload.put("quality_score", totalRegDocs > 0 ? (double) uploadedDocs / totalRegDocs : 0.0);
        kbPayload.put("quality_details", "Auto-generated from uploaded/total ratio");
        kbPayload.putObject("chunking_info").put("status", "not_available");
        kbPayload.putObject("embedding_info").put("status", "not_available");

        int version = resolveNextVersion(countryId);
        String kbJson;
        try {
            kbJson = objectMapper.writeValueAsString(kbPayload);
        } catch (JsonProcessingException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to serialize KB payload", e);
        }

        RegulationKbVersion entity = new RegulationKbVersion(country, version, kbJson);
        RegulationKbVersion saved = kbVersionRepository.save(entity);
        return toResponse(saved);
    }

    public KBVersionResponse generate(Long countryId) {
        return generate(countryId, null);
    }

    public KBVersionResponse getLatest(Long countryId) {
        RegulationKbVersion version = kbVersionRepository.findFirstByCountryIdOrderByVersionDesc(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KB not found for country: " + countryId));
        return toResponse(version);
    }

    public List<KBVersionResponse> getVersions(Long countryId) {
        if (!countryRepository.existsById(countryId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found");
        }
        return kbVersionRepository.findByCountryIdOrderByVersionDesc(countryId)
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public KBVersionResponse saveFromFastApiResponse(KBGenerateResponse response) {
        if (response == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "response is required");
        }
        Country country = countryRepository.findById(response.countryId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found: " + response.countryId()));

        int version = resolveNextVersion(country.getId());
        RegulationKbVersion entity = new RegulationKbVersion(country, version, response.kbJson().toString());
        RegulationKbVersion saved = kbVersionRepository.save(entity);
        return toResponse(saved);
    }

    @Transactional
    public int deleteAllForCountry(Long countryId) {
        if (!countryRepository.existsById(countryId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found");
        }
        long deleted = kbVersionRepository.deleteByCountryId(countryId);
        return (int) deleted;
    }

    @Transactional
    public int deleteCurrent(Long countryId) {
        RegulationKbVersion version = kbVersionRepository.findFirstByCountryIdOrderByVersionDesc(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "KB not found for country: " + countryId));
        kbVersionRepository.delete(version);
        return 1;
    }

    public KBQueryResponse query(Long countryId, String question, Integer topK) {
        if (!StringUtils.hasText(question)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question is required");
        }
        Country country = countryRepository.findById(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));
        VectorSearchResponse response = fastApiClient.searchKnowledgeBase(country.getCode(), question, topK, true);
        List<KBQuerySource> sources = response != null && response.hits() != null
                ? response.hits().stream()
                .map(res -> {
                    String source = null;
                    if (StringUtils.hasText(res.fileName())) {
                        source = res.fileName();
                    } else if (StringUtils.hasText(res.sourceUrl())) {
                        source = res.sourceUrl();
                    } else if (StringUtils.hasText(res.docId())) {
                        source = res.docId();
                    }
                    return new KBQuerySource(res.id(), source, res.score(), res.text());
                })
                .toList()
                : List.of();
        String answer = StringUtils.hasText(response != null ? response.answer() : null)
                ? response.answer()
                : (sources.isEmpty() ? null : sources.get(0).snippet());
        return new KBQueryResponse(answer, sources);
    }

    private void validateUploadResponse(String countryCode, DocumentUploadResponse response) {
        if (response == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FastAPI upload returned no response");
        }
        List<String> uploaded = response.uploaded() != null ? response.uploaded() : List.of();
        List<String> failed = response.failed() != null ? response.failed() : List.of();

        log.info("FastAPI upload result: country={} uploaded={} failed={}", countryCode, uploaded.size(), failed.size());
        if (!uploaded.isEmpty()) {
            log.debug("FastAPI uploaded files for {}: {}", countryCode, String.join(", ", uploaded));
        }
        if (!failed.isEmpty()) {
            String message = "FastAPI upload failed for files: " + String.join(", ", failed);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, message);
        }
    }

    private int resolveNextVersion(Long countryId) {
        Optional<RegulationKbVersion> latest = kbVersionRepository.findFirstByCountryIdOrderByVersionDesc(countryId);
        return latest.map(ver -> ver.getVersion() + 1).orElse(1);
    }

    private KBVersionResponse toResponse(RegulationKbVersion version) {
        JsonNode json;
        try {
            json = objectMapper.readTree(version.getKbJson());
        } catch (JsonProcessingException e) {
            log.warn("Failed to parse KB JSON for version {}: {}", version.getId(), e.getMessage());
            json = objectMapper.nullNode();
        }
        return new KBVersionResponse(
                version.getId(),
                version.getCountry().getId(),
                version.getVersion(),
                json,
                version.getCreatedAt() != null ? ISO_FORMATTER.format(version.getCreatedAt()) : null
        );
    }

    private CollectionStatsResponse fetchStatsSafely() {
        try {
            return fastApiClient.getCollectionStats();
        } catch (ResponseStatusException ex) {
            log.warn("FastAPI stats unavailable: {}", ex.getReason());
            return null;
        }
    }

    private List<MultipartFile> prepareFilesForFastApi(Long countryId, KBGenerateRequestBody request) {
        List<RegulationDocumentStatus> allowed = List.of(RegulationDocumentStatus.UPLOADED, RegulationDocumentStatus.EXISTING);
        List<MultipartFile> files = regulationDocumentRepository.findByCountryId(countryId)
                .stream()
                .filter(doc -> doc.getStatus() != null && allowed.contains(doc.getStatus()))
                .filter(doc -> StringUtils.hasText(doc.getS3Path()))
                .peek(doc -> assertObjectExists(doc.getS3Path()))
                .sorted((a, b) -> Long.compare(
                        a.getId() != null ? a.getId() : Long.MAX_VALUE,
                        b.getId() != null ? b.getId() : Long.MAX_VALUE))
                .map(doc -> toMultipartFile(doc))
                .toList();

        if (files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No uploaded documents available for KB generation");
        }
        Integer requestedCount = request != null ? request.documentCount() : null;
        if (requestedCount != null && requestedCount > 0 && requestedCount < files.size()) {
            return files.subList(0, requestedCount);
        }
        return files;
    }

    private MultipartFile toMultipartFile(com.labelable.backend.domain.document.RegulationDocument doc) {
        try {
            StoredFile stored = storageService.load(doc.getS3Path());
            String filename = StringUtils.hasText(doc.getFileName()) ? doc.getFileName() : "document-" + doc.getId();
            String contentType = StringUtils.hasText(stored.contentType()) ? stored.contentType() : "application/octet-stream";
            byte[] content = stored.content();
            log.info("Loaded file for KB: docId={}, path={}, bytes={}", doc.getId(), doc.getS3Path(), content != null ? content.length : 0);
            return new InMemoryMultipartFile("files", filename, contentType, content);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to load document from storage: " + doc.getS3Path(), ex);
        }
    }

    private void assertObjectExists(String path) {
        try {
            if (!storageService.exists(path)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "S3 object not found: " + path);
            }
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to verify S3 object: " + path, ex);
        }
    }
}
