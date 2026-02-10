package com.labelable.backend.domain.document;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "document_match", indexes = {
        @Index(name = "idx_match_tav", columnList = "tavily_doc_id"),
        @Index(name = "idx_match_reg", columnList = "regulation_doc_id")
})
public class DocumentMatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tavily_doc_id")
    private TavilyDocument tavilyDocument;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "regulation_doc_id")
    private RegulationDocument regulationDocument;

    @Enumerated(EnumType.STRING)
    @Column(name = "match_type", nullable = false, length = 30)
    private DocumentMatchType matchType;

    private Double similarity;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    protected DocumentMatch() {
    }

    public DocumentMatch(TavilyDocument tavilyDocument, RegulationDocument regulationDocument, DocumentMatchType matchType, Double similarity) {
        this.tavilyDocument = tavilyDocument;
        this.regulationDocument = regulationDocument;
        this.matchType = matchType;
        this.similarity = similarity;
    }

    public Long getId() {
        return id;
    }

    public TavilyDocument getTavilyDocument() {
        return tavilyDocument;
    }

    public RegulationDocument getRegulationDocument() {
        return regulationDocument;
    }

    public DocumentMatchType getMatchType() {
        return matchType;
    }

    public Double getSimilarity() {
        return similarity;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
