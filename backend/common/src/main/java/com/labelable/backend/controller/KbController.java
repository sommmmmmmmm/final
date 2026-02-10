package com.labelable.backend.controller;

import com.labelable.backend.dto.fastapi.CollectionStatsResponse;
import com.labelable.backend.dto.kb.KBDeleteResponse;
import com.labelable.backend.dto.kb.KBGenerateRequestBody;
import com.labelable.backend.dto.kb.KBQueryRequest;
import com.labelable.backend.dto.kb.KBQueryResponse;
import com.labelable.backend.dto.kb.KBVersionResponse;
import com.labelable.backend.service.KbService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/admin")
@Tag(name = "Knowledge Base", description = "규정 KB 관리 API")
public class KbController {

    private final KbService kbService;

    public KbController(KbService kbService) {
        this.kbService = kbService;
    }

    @PostMapping("/countries/{countryId}/kb")
    @Operation(summary = "KB 생성", description = "해당 국가의 규정 문서를 기반으로 Knowledge Base를 생성합니다.")
    public KBVersionResponse generate(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId,
            @RequestBody(required = false) KBGenerateRequestBody request) {
        return kbService.generate(countryId, request);
    }

    @GetMapping("/countries/{countryId}/kb")
    @Operation(summary = "최신 KB 조회", description = "해당 국가의 가장 최신 KB 메타데이터를 조회합니다.")
    public KBVersionResponse getLatest(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId) {
        return kbService.getLatest(countryId);
    }

    @GetMapping("/countries/{countryId}/kb/versions")
    @Operation(summary = "KB 버전 목록", description = "해당 국가의 KB 버전 목록을 조회합니다.")
    public List<KBVersionResponse> getVersions(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId) {
        return kbService.getVersions(countryId);
    }

    @DeleteMapping("/countries/{countryId}/kb")
    @Operation(summary = "KB 삭제", description = "해당 국가의 현재 KB를 삭제합니다.")
    public KBDeleteResponse delete(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId) {
        int deleted = kbService.deleteCurrent(countryId);
        return new KBDeleteResponse(deleted);
    }

    @PostMapping("/countries/{countryId}/kb/query")
    @Operation(summary = "KB 질의응답", description = "KB를 검색하여 답변과 소스 목록을 반환합니다.")
    public KBQueryResponse query(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId,
            @RequestBody KBQueryRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "question is required");
        }
        return kbService.query(countryId, request.question(), request.topK());
    }

    @GetMapping("/kb/stats")
    @Operation(summary = "KB 통계 조회", description = "FastAPI의 /api/v1/kb/stats 결과를 반환합니다.")
    public CollectionStatsResponse stats() {
        return kbService.stats();
    }
}
