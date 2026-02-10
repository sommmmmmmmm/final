package com.labelable.backend.domain.document;

import com.labelable.backend.domain.country.Country;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "regulation_document", indexes = {
        @Index(name = "idx_reg_country", columnList = "country_id")
})
public class RegulationDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "country_id")
    private Country country;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tavily_doc_id")
    private TavilyDocument tavilyDocument;

    @Column(name = "file_name", length = 500)
    private String fileName;

    @Column(name = "s3_path", length = 1000)
    private String s3Path;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RegulationDocumentStatus status = RegulationDocumentStatus.MISSING;

    @Column(name = "uploaded_at")
    private LocalDateTime uploadedAt;

    protected RegulationDocument() {
    }

    public RegulationDocument(Country country, TavilyDocument tavilyDocument, String fileName, String s3Path, RegulationDocumentStatus status) {
        this.country = country;
        this.tavilyDocument = tavilyDocument;
        this.fileName = fileName;
        this.s3Path = s3Path;
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public Country getCountry() {
        return country;
    }

    public TavilyDocument getTavilyDocument() {
        return tavilyDocument;
    }

    public String getFileName() {
        return fileName;
    }

    public String getS3Path() {
        return s3Path;
    }

    public RegulationDocumentStatus getStatus() {
        return status;
    }

    public LocalDateTime getUploadedAt() {
        return uploadedAt;
    }

    public void detachTavilyDocument() {
        this.tavilyDocument = null;
    }

    public void markUploaded(String s3Path, String fileName) {
        this.status = RegulationDocumentStatus.UPLOADED;
        this.s3Path = s3Path;
        this.fileName = fileName;
        this.uploadedAt = LocalDateTime.now();
    }

    public void rename(String title) {
        this.fileName = title;
    }
}
