package com.labelable.backend.domain.document;

import com.labelable.backend.domain.country.Country;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "tavily_document", indexes = {
        @Index(name = "idx_tav_country", columnList = "country_id")
})
public class TavilyDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "country_id")
    private Country country;

    @Column(nullable = false, length = 500)
    private String title;

    @Column(name = "source_url", columnDefinition = "TEXT")
    private String sourceUrl;

    @Column(columnDefinition = "TEXT")
    private String summary;

    private Double confidence;

    @CreationTimestamp
    @Column(name = "crawled_at", nullable = false, updatable = false)
    private LocalDateTime crawledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", length = 20)
    private TavilyDocumentReviewStatus reviewStatus = TavilyDocumentReviewStatus.PENDING;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    protected TavilyDocument() {
    }

    public TavilyDocument(Country country, String title, String sourceUrl, String summary, Double confidence) {
        this.country = country;
        this.title = title;
        this.sourceUrl = sourceUrl;
        this.summary = summary;
        this.confidence = confidence;
    }

    public Long getId() {
        return id;
    }

    public Country getCountry() {
        return country;
    }

    public String getTitle() {
        return title;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public String getSummary() {
        return summary;
    }

    public Double getConfidence() {
        return confidence;
    }

    public LocalDateTime getCrawledAt() {
        return crawledAt;
    }

    public void updateFrom(String title, String sourceUrl, String summary, Double confidence) {
        this.title = title;
        this.sourceUrl = sourceUrl;
        this.summary = summary;
        this.confidence = confidence;
    }

    public TavilyDocumentReviewStatus getReviewStatus() {
        return reviewStatus;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void approve() {
        this.reviewStatus = TavilyDocumentReviewStatus.APPROVED;
        this.reviewedAt = LocalDateTime.now();
        this.rejectionReason = null;
    }

    public void reject(String reason) {
        this.reviewStatus = TavilyDocumentReviewStatus.REJECTED;
        this.reviewedAt = LocalDateTime.now();
        this.rejectionReason = reason;
    }

    public void resetReviewStatus() {
        this.reviewStatus = TavilyDocumentReviewStatus.PENDING;
        this.reviewedAt = null;
        this.rejectionReason = null;
    }

    public void updateTitle(String title) {
        if (title != null) {
            this.title = title;
        }
    }

    public void updateReviewStatus(TavilyDocumentReviewStatus status) {
        if (status == null) {
            return;
        }
        if (status == TavilyDocumentReviewStatus.PENDING) {
            resetReviewStatus();
        } else if (status == TavilyDocumentReviewStatus.APPROVED) {
            approve();
        } else if (status == TavilyDocumentReviewStatus.REJECTED) {
            reject(this.rejectionReason);
        }
    }
}
