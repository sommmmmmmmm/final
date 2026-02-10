package com.labelable.backend.service.mapper;

import com.labelable.backend.domain.document.DocumentMatch;
import com.labelable.backend.domain.document.DocumentMatchType;
import com.labelable.backend.domain.document.RegulationDocument;
import com.labelable.backend.domain.document.RegulationDocumentStatus;
import com.labelable.backend.domain.document.TavilyDocument;
import com.labelable.backend.dto.document.DocumentMatchItem;
import com.labelable.backend.dto.document.RegulationDocumentDto;
import com.labelable.backend.dto.document.TavilyDocumentDto;

import java.time.format.DateTimeFormatter;

public final class DocumentMapper {

    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private DocumentMapper() {
    }

    public static TavilyDocumentDto toDto(TavilyDocument entity) {
        if (entity == null) {
            return null;
        }
        return new TavilyDocumentDto(
                entity.getId(),
                entity.getTitle(),
                entity.getSourceUrl(),
                entity.getSummary(),
                entity.getConfidence(),
                entity.getReviewStatus() != null ? entity.getReviewStatus().name() : null,
                entity.getReviewedAt() != null ? ISO_FORMATTER.format(entity.getReviewedAt()) : null,
                entity.getRejectionReason());
    }

    public static RegulationDocumentDto toDto(RegulationDocument entity) {
        if (entity == null) {
            return null;
        }
        return new RegulationDocumentDto(
                entity.getId(),
                entity.getCountry().getId(),
                entity.getTavilyDocument() != null ? entity.getTavilyDocument().getId() : null,
                entity.getFileName(),
                entity.getS3Path(),
                entity.getStatus() != null ? entity.getStatus().name().toLowerCase() : null,
                entity.getUploadedAt() != null ? ISO_FORMATTER.format(entity.getUploadedAt()) : null);
    }

    public static DocumentMatchItem toDto(DocumentMatch entity) {
        if (entity == null) {
            return null;
        }
        return new DocumentMatchItem(
                entity.getTavilyDocument() != null ? entity.getTavilyDocument().getId() : null,
                entity.getRegulationDocument() != null ? entity.getRegulationDocument().getId() : null,
                entity.getSimilarity(),
                entity.getMatchType() != null ? toMatchTypeString(entity.getMatchType()) : null);
    }

    public static DocumentMatchType toMatchTypeEnum(String matchType) {
        if (matchType == null) {
            return DocumentMatchType.NOT_FOUND;
        }
        return DocumentMatchType.valueOf(matchType.toUpperCase());
    }

    public static String toMatchTypeString(DocumentMatchType matchType) {
        return matchType.name().toLowerCase();
    }

    public static RegulationDocumentStatus toRegulationStatus(String status) {
        if (status == null) {
            return null;
        }
        return RegulationDocumentStatus.valueOf(status.toUpperCase());
    }
}
