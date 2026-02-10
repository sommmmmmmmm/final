package com.labelable.backend.domain.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentMatchRepository extends JpaRepository<DocumentMatch, Long> {
    List<DocumentMatch> findByTavilyDocumentCountryId(Long countryId);

    List<DocumentMatch> findByTavilyDocumentIdIn(List<Long> tavilyDocIds);

    List<DocumentMatch> findByRegulationDocumentIdIn(List<Long> regulationDocIds);
}
