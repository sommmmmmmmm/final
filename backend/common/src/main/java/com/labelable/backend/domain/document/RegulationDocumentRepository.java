package com.labelable.backend.domain.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RegulationDocumentRepository extends JpaRepository<RegulationDocument, Long> {
    List<RegulationDocument> findByCountryId(Long countryId);

    long countByCountryId(Long countryId);

    long countByCountryIdAndStatus(Long countryId, RegulationDocumentStatus status);

    List<RegulationDocument> findByTavilyDocumentIdIn(List<Long> tavilyDocIds);

    RegulationDocument findFirstByTavilyDocumentId(Long tavilyDocId);
}
