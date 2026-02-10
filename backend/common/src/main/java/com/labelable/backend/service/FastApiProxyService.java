package com.labelable.backend.service;

import com.labelable.backend.domain.country.Country;
import com.labelable.backend.domain.country.CountryRepository;
import com.labelable.backend.domain.country.CountryStatus;
import com.labelable.backend.dto.fastapi.CollectionStatsResponse;
import com.labelable.backend.dto.fastapi.DocumentUploadResponse;
import com.labelable.backend.dto.fastapi.FastApiHealthResponse;
import com.labelable.backend.dto.fastapi.RegulationSearchRequest;
import com.labelable.backend.dto.fastapi.RegulationSearchResponse;
import com.labelable.backend.dto.fastapi.VectorSearchResponse;
import com.labelable.backend.infra.fastapi.FastApiClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class FastApiProxyService {

    private static final Logger log = LoggerFactory.getLogger(FastApiProxyService.class);

    private final FastApiClient fastApiClient;
    private final CountryRepository countryRepository;
    private final TavilyDocumentService tavilyDocumentService;

    public FastApiProxyService(FastApiClient fastApiClient,
                               CountryRepository countryRepository,
                               TavilyDocumentService tavilyDocumentService) {
        this.fastApiClient = fastApiClient;
        this.countryRepository = countryRepository;
        this.tavilyDocumentService = tavilyDocumentService;
    }

    public RegulationSearchResponse searchRegulations(RegulationSearchRequest request) {
        if (request == null || !StringUtils.hasText(request.country())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "country is required");
        }
        RegulationSearchResponse response = fastApiClient.searchRegulations(
                request.country(),
                request.maxResults(),
                request.searchDepth(),
                request.useLlmOptimization()
        );
        persistSearchResult(request.country(), response);
        return response;
    }

    public DocumentUploadResponse uploadDocuments(String countryCode, List<MultipartFile> files) {
        if (!StringUtils.hasText(countryCode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "countryCode is required");
        }
        if (CollectionUtils.isEmpty(files)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "files are required");
        }
        return fastApiClient.uploadDocuments(countryCode, files);
    }

    public VectorSearchResponse searchKnowledgeBase(String countryCode, String query, Integer topK, Boolean withAnswer) {
        if (!StringUtils.hasText(countryCode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "countryCode is required");
        }
        if (!StringUtils.hasText(query)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "query is required");
        }
        return fastApiClient.searchKnowledgeBase(countryCode, query, topK, withAnswer);
    }

    public CollectionStatsResponse getCollectionStats() {
        return fastApiClient.getCollectionStats();
    }

    public FastApiHealthResponse health() {
        return fastApiClient.health();
    }

    private void persistSearchResult(String requestedCountry, RegulationSearchResponse response) {
        if (response == null || response.documents() == null || response.documents().isEmpty()) {
            return;
        }
        Optional<Country> countryOpt = findCountryByCodeGuess(requestedCountry);
        if (countryOpt.isEmpty()) {
            log.debug("Skip persistence: country {} not registered", requestedCountry);
            return;
        }
        Country country = countryOpt.get();
        tavilyDocumentService.upsertDocuments(country, response.documents());
        country.updateStatus(CountryStatus.READY);
        countryRepository.save(country);
    }

    private Optional<Country> findCountryByCodeGuess(String value) {
        if (!StringUtils.hasText(value)) {
            return Optional.empty();
        }
        Optional<Country> direct = countryRepository.findByCode(value);
        if (direct.isPresent()) {
            return direct;
        }
        return countryRepository.findByCode(value.toUpperCase(Locale.ROOT));
    }
}
