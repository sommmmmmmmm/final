package com.labelable.backend.service;

import com.labelable.backend.domain.country.Country;
import com.labelable.backend.domain.document.TavilyDocument;
import com.labelable.backend.domain.document.TavilyDocumentRepository;
import com.labelable.backend.domain.document.TavilyDocumentReviewStatus;
import com.labelable.backend.dto.document.TavilyDocumentDto;
import com.labelable.backend.dto.fastapi.RegulationSearchDocument;
import com.labelable.backend.service.mapper.DocumentMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class TavilyDocumentService {

    private final TavilyDocumentRepository tavilyDocumentRepository;

    public TavilyDocumentService(TavilyDocumentRepository tavilyDocumentRepository) {
        this.tavilyDocumentRepository = tavilyDocumentRepository;
    }

    public void upsertDocuments(Country country, List<RegulationSearchDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return;
        }
        List<TavilyDocument> toSave = new ArrayList<>();
        for (RegulationSearchDocument dto : documents) {
            String sourceUrl = resolveUrl(dto);
            String title = dto.title();
            if (!StringUtils.hasText(title)) {
                title = dto.fileName();
            }
            if (!StringUtils.hasText(sourceUrl) && !StringUtils.hasText(title)) {
                continue;
            }
            TavilyDocument existing = findExisting(country.getId(), sourceUrl, title);
            if (existing == null) {
                toSave.add(new TavilyDocument(country, title, sourceUrl, dto.description(), dto.credibilityScore()));
            } else {
                existing.updateFrom(title, sourceUrl, dto.description(), dto.credibilityScore());
                toSave.add(existing);
            }
        }
        if (!toSave.isEmpty()) {
            tavilyDocumentRepository.saveAll(toSave);
        }
    }

    private TavilyDocument findExisting(Long countryId, String sourceUrl, String title) {
        if (StringUtils.hasText(sourceUrl)) {
            return tavilyDocumentRepository.findByCountryIdAndSourceUrl(countryId, sourceUrl).orElse(null);
        }
        if (StringUtils.hasText(title)) {
            return tavilyDocumentRepository.findByCountryIdAndTitle(countryId, title).orElse(null);
        }
        return null;
    }

    private String resolveUrl(RegulationSearchDocument dto) {
        if (dto == null) {
            return null;
        }
        if (StringUtils.hasText(dto.downloadUrl())) {
            return dto.downloadUrl();
        }
        return dto.url();
    }

    // ===== 검토 관련 메서드 =====

    public List<TavilyDocumentDto> getPendingDocuments(Long countryId) {
        return tavilyDocumentRepository.findByCountryIdAndReviewStatus(countryId, TavilyDocumentReviewStatus.PENDING)
                .stream()
                .map(DocumentMapper::toDto)
                .toList();
    }

    public List<TavilyDocumentDto> getApprovedDocuments(Long countryId) {
        return tavilyDocumentRepository.findByCountryIdAndReviewStatus(countryId, TavilyDocumentReviewStatus.APPROVED)
                .stream()
                .map(DocumentMapper::toDto)
                .toList();
    }

    public List<TavilyDocumentDto> getRejectedDocuments(Long countryId) {
        return tavilyDocumentRepository.findByCountryIdAndReviewStatus(countryId, TavilyDocumentReviewStatus.REJECTED)
                .stream()
                .map(DocumentMapper::toDto)
                .toList();
    }

    public List<TavilyDocumentDto> getDocumentsByType(Long countryId, String type) {
        TavilyDocumentReviewStatus status = parseStatus(type);
        return tavilyDocumentRepository.findByCountryIdAndReviewStatus(countryId, status)
                .stream()
                .map(DocumentMapper::toDto)
                .toList();
    }

    @Transactional
    public TavilyDocumentDto approveDocument(Long documentId) {
        TavilyDocument doc = tavilyDocumentRepository.findById(documentId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found: " + documentId));
        doc.approve();
        return DocumentMapper.toDto(tavilyDocumentRepository.save(doc));
    }

    @Transactional
    public TavilyDocumentDto rejectDocument(Long documentId, String reason) {
        TavilyDocument doc = tavilyDocumentRepository.findById(documentId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found: " + documentId));
        doc.reject(reason);
        return DocumentMapper.toDto(tavilyDocumentRepository.save(doc));
    }

    @Transactional
    public List<TavilyDocumentDto> batchApprove(List<Long> documentIds) {
        List<TavilyDocument> docs = tavilyDocumentRepository.findByIdIn(documentIds);
        docs.forEach(TavilyDocument::approve);
        return tavilyDocumentRepository.saveAll(docs).stream()
                .map(DocumentMapper::toDto)
                .toList();
    }

    @Transactional
    public List<TavilyDocumentDto> batchReject(List<Long> documentIds, String reason) {
        List<TavilyDocument> docs = tavilyDocumentRepository.findByIdIn(documentIds);
        docs.forEach(doc -> doc.reject(reason));
        return tavilyDocumentRepository.saveAll(docs).stream()
                .map(DocumentMapper::toDto)
                .toList();
    }

    @Transactional
    public TavilyDocumentDto updateDocument(Long countryId, Long documentId, String title, String status) {
        TavilyDocument doc = tavilyDocumentRepository.findById(documentId)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found: " + documentId));
        if (!doc.getCountry().getId().equals(countryId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document does not belong to country");
        }
        if (StringUtils.hasText(title)) {
            doc.updateTitle(title);
        }
        if (StringUtils.hasText(status)) {
            TavilyDocumentReviewStatus reviewStatus = parseStatus(status);
            if (reviewStatus == TavilyDocumentReviewStatus.APPROVED) {
                doc.approve();
            } else if (reviewStatus == TavilyDocumentReviewStatus.REJECTED) {
                doc.reject(doc.getRejectionReason());
            } else {
                doc.resetReviewStatus();
            }
        }
        return DocumentMapper.toDto(tavilyDocumentRepository.save(doc));
    }

    private TavilyDocumentReviewStatus parseStatus(String value) {
        if (!StringUtils.hasText(value)) {
            return TavilyDocumentReviewStatus.PENDING;
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "pending":
                return TavilyDocumentReviewStatus.PENDING;
            case "approved":
                return TavilyDocumentReviewStatus.APPROVED;
            case "rejected":
                return TavilyDocumentReviewStatus.REJECTED;
            default:
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported status: " + value);
        }
    }
}
