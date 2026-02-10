package com.labelable.backend.controller;

import com.labelable.backend.dto.document.DocumentBulkDeleteRequest;
import com.labelable.backend.dto.document.DocumentDeleteRequest;
import com.labelable.backend.dto.document.DocumentDeleteResponse;
import com.labelable.backend.dto.document.DocumentUpdateRequest;
import com.labelable.backend.dto.document.DocumentWithMatchDto;
import com.labelable.backend.dto.document.RegulationDocumentDto;
import com.labelable.backend.dto.document.TavilyBatchReviewRequest;
import com.labelable.backend.dto.document.TavilyDocumentDto;
import com.labelable.backend.dto.document.TavilyDocumentReviewRequest;
import com.labelable.backend.dto.document.TavilyDocumentUpdateRequest;
import com.labelable.backend.service.DocumentService;
import com.labelable.backend.service.TavilyDocumentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

@RestController
@Tag(name = "Document", description = "문서 관리 API")
public class DocumentController {

    private final DocumentService documentService;
    private final TavilyDocumentService tavilyDocumentService;

    public DocumentController(DocumentService documentService, TavilyDocumentService tavilyDocumentService) {
        this.documentService = documentService;
        this.tavilyDocumentService = tavilyDocumentService;
    }

    @GetMapping("/admin/countries/{countryId}/documents")
    @Operation(summary = "문서 목록 조회", description = "해당 국가의 업로드된 규정 문서를 조회합니다.")
    public List<DocumentWithMatchDto> listDocuments(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId) {
        return documentService.getRegulationDocuments(countryId);
    }

    @PostMapping(value = "/admin/countries/{countryId}/documents", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "문서 업로드", description = "규정 문서를 업로드하여 저장하고 인덱싱합니다.")
    public DocumentWithMatchDto uploadDocument(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId,
            @Parameter(description = "업로드할 파일") @RequestPart("file") MultipartFile file,
            @Parameter(description = "선택적 제목") @RequestPart(name = "title", required = false) String title) {
        return documentService.createManualDocument(countryId, file, title);
    }

    @PutMapping("/admin/countries/{countryId}/documents/{documentId}")
    @Operation(summary = "문서 이름 변경", description = "업로드된 문서의 제목을 변경합니다.")
    public DocumentWithMatchDto renameDocument(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @Parameter(description = "문서 ID") @PathVariable Long documentId,
            @RequestBody DocumentUpdateRequest request) {
        return documentService.renameDocument(countryId, documentId, request != null ? request.title() : null);
    }

    @DeleteMapping("/admin/countries/{countryId}/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "문서 삭제", description = "업로드된 문서를 삭제합니다.")
    public void deleteDocument(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @Parameter(description = "문서 ID") @PathVariable Long documentId) {
        documentService.deleteRegulationDocument(countryId, documentId);
    }

    @PostMapping("/admin/countries/{countryId}/documents/bulk-delete")
    @Operation(summary = "문서 일괄 삭제", description = "여러 문서를 일괄 삭제합니다.")
    public int bulkDeleteDocuments(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @RequestBody DocumentBulkDeleteRequest request) {
        return documentService.bulkDeleteRegulationDocuments(countryId, request != null ? request.ids() : null);
    }

    @PostMapping("/admin/documents/{documentId}/upload")
    @Operation(summary = "문서 업로드", description = "누락된 규정 문서를 S3에 업로드합니다.")
    public RegulationDocumentDto upload(
            @Parameter(description = "문서 ID", example = "1") @PathVariable Long documentId,
            @Parameter(description = "업로드할 파일 (PDF, DOCX 등)") @RequestParam("file") MultipartFile file) {
        return documentService.uploadMissingDocument(documentId, file);
    }

    @PostMapping("/admin/documents/batch-delete")
    @Operation(summary = "문서 일괄 삭제", description = "선택한 Tavily/규정 문서를 삭제합니다.")
    public DocumentDeleteResponse batchDelete(@RequestBody DocumentDeleteRequest request) {
        return documentService.deleteDocuments(request);
    }

    // ===== Tavily 문서 검토 API =====

    @GetMapping("/admin/countries/{countryId}/tavily-documents/{type}")
    @Operation(summary = "Tavily 문서 목록", description = "pending/approved/rejected 상태별로 Tavily 문서를 조회합니다.")
    public List<TavilyDocumentDto> listByType(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId,
            @Parameter(description = "문서 상태 (pending|approved|rejected)") @PathVariable String type) {
        return tavilyDocumentService.getDocumentsByType(countryId, type);
    }

    @PostMapping(value = "/admin/countries/{countryId}/tavily-documents/{documentId}/upload", consumes = "multipart/form-data")
    @Operation(summary = "Tavily 문서 업로드", description = "발견된 문서에 대해 실제 PDF를 업로드/연결합니다.")
    public DocumentWithMatchDto uploadForTavily(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @Parameter(description = "Tavily 문서 ID") @PathVariable Long documentId,
            @RequestPart("file") MultipartFile file) {
        return documentService.uploadForTavily(countryId, documentId, file);
    }

    @PatchMapping("/admin/countries/{countryId}/tavily-documents/{documentId}")
    @Operation(summary = "Tavily 문서 업데이트", description = "제목이나 상태를 수정합니다.")
    public TavilyDocumentDto updateTavily(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @Parameter(description = "Tavily 문서 ID") @PathVariable Long documentId,
            @RequestBody(required = false) TavilyDocumentUpdateRequest request) {
        String title = request != null ? request.title() : null;
        String status = request != null ? request.status() : null;
        return tavilyDocumentService.updateDocument(countryId, documentId, title, status);
    }

    @DeleteMapping("/admin/countries/{countryId}/tavily-documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Tavily 문서 삭제", description = "발견된 문서를 제거하고 연결된 매칭을 정리합니다.")
    public void deleteTavily(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @Parameter(description = "Tavily 문서 ID") @PathVariable Long documentId) {
        documentService.deleteTavilyDocument(countryId, documentId);
    }

    @PostMapping("/admin/tavily-documents/{documentId}/approve")
    @Operation(summary = "문서 승인", description = "Tavily 문서를 승인하여 업로드 대상으로 지정합니다.")
    public TavilyDocumentDto approveDocument(
            @Parameter(description = "Tavily 문서 ID", example = "1") @PathVariable Long documentId) {
        return tavilyDocumentService.approveDocument(documentId);
    }

    @PostMapping("/admin/tavily-documents/{documentId}/reject")
    @Operation(summary = "문서 거부", description = "Tavily 문서를 거부하여 제외합니다.")
    public TavilyDocumentDto rejectDocument(
            @Parameter(description = "Tavily 문서 ID", example = "1") @PathVariable Long documentId,
            @RequestBody(required = false) TavilyDocumentReviewRequest request) {
        String reason = request != null ? request.rejectionReason() : null;
        return tavilyDocumentService.rejectDocument(documentId, reason);
    }

    @PostMapping("/admin/tavily-documents/batch-approve")
    @Operation(summary = "문서 일괄 승인", description = "여러 Tavily 문서를 일괄 승인합니다.")
    public List<TavilyDocumentDto> batchApprove(@RequestBody List<Long> documentIds) {
        return tavilyDocumentService.batchApprove(documentIds);
    }

    @PostMapping("/admin/tavily-documents/batch-reject")
    @Operation(summary = "문서 일괄 거부", description = "여러 Tavily 문서를 일괄 거부합니다.")
    public List<TavilyDocumentDto> batchReject(@RequestBody TavilyBatchReviewRequest request) {
        return tavilyDocumentService.batchReject(request.documentIds(), request.rejectionReason());
    }
}
