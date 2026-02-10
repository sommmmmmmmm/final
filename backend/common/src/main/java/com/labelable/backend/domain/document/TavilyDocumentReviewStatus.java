package com.labelable.backend.domain.document;

public enum TavilyDocumentReviewStatus {
    PENDING, // 검토 대기
    APPROVED, // 승인됨 (업로드 대상)
    REJECTED // 거부됨 (제외)
}
