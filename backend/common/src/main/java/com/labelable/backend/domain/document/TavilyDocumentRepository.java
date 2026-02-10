package com.labelable.backend.domain.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TavilyDocumentRepository extends JpaRepository<TavilyDocument, Long> {
    List<TavilyDocument> findByCountryId(Long countryId);

    long countByCountryId(Long countryId);

    Optional<TavilyDocument> findByCountryIdAndSourceUrl(Long countryId, String sourceUrl);

    Optional<TavilyDocument> findByCountryIdAndTitle(Long countryId, String title);

    List<TavilyDocument> findByCountryIdAndReviewStatus(Long countryId, TavilyDocumentReviewStatus reviewStatus);

    List<TavilyDocument> findByIdIn(List<Long> ids);
}
