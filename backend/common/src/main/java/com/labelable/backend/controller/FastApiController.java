package com.labelable.backend.controller;

import com.labelable.backend.dto.fastapi.CollectionStatsResponse;
import com.labelable.backend.dto.fastapi.DocumentUploadResponse;
import com.labelable.backend.dto.fastapi.FastApiHealthResponse;
import com.labelable.backend.dto.fastapi.RegulationSearchRequest;
import com.labelable.backend.dto.fastapi.RegulationSearchResponse;
import com.labelable.backend.dto.fastapi.VectorSearchResponse;
import com.labelable.backend.service.FastApiProxyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/fastapi")
@Tag(name = "FastAPI Proxy", description = "FastAPI 서버 프록시 API (내부 테스트용)")
public class FastApiController {

    private final FastApiProxyService fastApiProxyService;

    public FastApiController(FastApiProxyService fastApiProxyService) {
        this.fastApiProxyService = fastApiProxyService;
    }

    @PostMapping("/search/regulations")
    @Operation(summary = "규정 검색", description = "FastAPI의 /api/v1/search/regulations를 호출합니다.")
    public RegulationSearchResponse searchRegulations(@RequestBody RegulationSearchRequest request) {
        return fastApiProxyService.searchRegulations(request);
    }

    @PostMapping(value = "/documents/{countryCode}", consumes = "multipart/form-data")
    @Operation(summary = "문서 업로드", description = "FastAPI의 /api/v1/documents/{country_code}를 호출해 문서를 업로드/인덱싱합니다.")
    public DocumentUploadResponse uploadDocuments(@PathVariable String countryCode,
                                                  @RequestPart("files") List<MultipartFile> files) {
        return fastApiProxyService.uploadDocuments(countryCode, files);
    }

    @GetMapping("/kb/search/{countryCode}")
    @Operation(summary = "KB 검색", description = "FastAPI의 /api/v1/kb/search/{country_code}를 프록시합니다.")
    public VectorSearchResponse kbSearch(@PathVariable String countryCode,
                                         @RequestParam("q") String query,
                                         @RequestParam(value = "top_k", required = false) Integer topK,
                                         @RequestParam(value = "topK", required = false) Integer topKLegacy,
                                         @RequestParam(value = "with_answer", required = false) Boolean withAnswer) {
        Integer resolvedTopK = topK != null ? topK : topKLegacy;
        return fastApiProxyService.searchKnowledgeBase(countryCode, query, resolvedTopK, withAnswer);
    }

    @GetMapping("/kb/stats")
    @Operation(summary = "KB 통계", description = "FastAPI의 /api/v1/kb/stats 결과를 반환합니다.")
    public CollectionStatsResponse kbStats() {
        return fastApiProxyService.getCollectionStats();
    }

    @GetMapping("/health")
    @Operation(summary = "FastAPI 헬스 체크", description = "FastAPI 헬스 상태를 조회합니다.")
    public FastApiHealthResponse health() {
        return fastApiProxyService.health();
    }
}
