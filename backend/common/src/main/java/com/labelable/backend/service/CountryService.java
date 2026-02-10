package com.labelable.backend.service;

import com.labelable.backend.domain.country.Country;
import com.labelable.backend.domain.country.CountryRepository;
import com.labelable.backend.domain.country.CountryStatus;
import com.labelable.backend.domain.document.DocumentMatchRepository;
import com.labelable.backend.domain.document.RegulationDocument;
import com.labelable.backend.domain.document.RegulationDocumentRepository;
import com.labelable.backend.domain.document.TavilyDocument;
import com.labelable.backend.domain.document.TavilyDocumentRepository;
import com.labelable.backend.domain.kb.RegulationKbVersionRepository;
import com.labelable.backend.dto.country.CountryRequest;
import com.labelable.backend.dto.country.CountryResponse;
import com.labelable.backend.dto.country.CountryStatusUpdateRequest;
import com.labelable.backend.dto.fastapi.RegulationSearchResponse;
import com.labelable.backend.infra.fastapi.FastApiClient;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class CountryService {

    private final CountryRepository countryRepository;
    private final RegulationDocumentRepository regulationDocumentRepository;
    private final TavilyDocumentRepository tavilyDocumentRepository;
    private final DocumentMatchRepository documentMatchRepository;
    private final RegulationKbVersionRepository kbVersionRepository;
    private final TavilyDocumentService tavilyDocumentService;
    private final FastApiClient fastApiClient;

    public CountryService(CountryRepository countryRepository,
                          RegulationDocumentRepository regulationDocumentRepository,
                          TavilyDocumentRepository tavilyDocumentRepository,
                          DocumentMatchRepository documentMatchRepository,
                          RegulationKbVersionRepository kbVersionRepository,
                          TavilyDocumentService tavilyDocumentService,
                          FastApiClient fastApiClient) {
        this.countryRepository = countryRepository;
        this.regulationDocumentRepository = regulationDocumentRepository;
        this.tavilyDocumentRepository = tavilyDocumentRepository;
        this.documentMatchRepository = documentMatchRepository;
        this.kbVersionRepository = kbVersionRepository;
        this.tavilyDocumentService = tavilyDocumentService;
        this.fastApiClient = fastApiClient;
    }

    public List<CountryResponse> getCountries() {
        return countryRepository.findAll()
                .stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    public CountryResponse createCountry(CountryRequest request) {
        validateCountryRequest(request, true);
        CountryStatus status = parseStatus(request.status(), CountryStatus.NOT_READY);
        Country country = new Country(request.name(), request.code());
        country.updateStatus(status);
        return toResponse(countryRepository.save(country));
    }

    public CountryResponse updateCountry(Long id, CountryRequest request) {
        validateCountryRequest(request, false);
        Country country = countryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));

        if (isChangingCode(country.getCode(), request.code()) && countryRepository.findByCode(request.code()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Country code already exists: " + request.code());
        }

        CountryStatus status = parseStatus(request.status(), null);
        country.update(request.name(), request.code(), status);
        return toResponse(countryRepository.save(country));
    }

    public CountryResponse updateStatus(Long id, CountryStatusUpdateRequest request) {
        if (request == null || !hasText(request.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status is required");
        }
        Country country = countryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));
        CountryStatus status = parseStatus(request.status(), null);
        country.updateStatus(status);
        return toResponse(countryRepository.save(country));
    }

    @Transactional
    public void deleteCountry(Long id) {
        Country country = countryRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));

        List<RegulationDocument> regDocs = regulationDocumentRepository.findByCountryId(id);
        List<Long> regDocIds = regDocs.stream().map(RegulationDocument::getId).filter(Objects::nonNull).toList();
        List<TavilyDocument> tavilyDocs = tavilyDocumentRepository.findByCountryId(id);
        List<Long> tavilyIds = tavilyDocs.stream().map(TavilyDocument::getId).filter(Objects::nonNull).toList();

        if (!regDocIds.isEmpty()) {
            var regMatches = documentMatchRepository.findByRegulationDocumentIdIn(regDocIds);
            if (!regMatches.isEmpty()) {
                documentMatchRepository.deleteAll(regMatches);
            }
        }
        if (!tavilyIds.isEmpty()) {
            var tavMatches = documentMatchRepository.findByTavilyDocumentIdIn(tavilyIds);
            if (!tavMatches.isEmpty()) {
                documentMatchRepository.deleteAll(tavMatches);
            }
        }

        if (!regDocs.isEmpty()) {
            regulationDocumentRepository.deleteAll(regDocs);
        }
        if (!tavilyDocs.isEmpty()) {
            tavilyDocumentRepository.deleteAll(tavilyDocs);
        }
        kbVersionRepository.deleteByCountryId(id);
        countryRepository.delete(country);
    }

    @Transactional
    public int bulkDelete(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids are required");
        }
        HashSet<Long> unique = new HashSet<>(ids);
        unique.forEach(this::deleteCountry);
        return unique.size();
    }

    public RegulationSearchResponse crawlCountry(Long countryId, Integer maxResults) {
        Country country = countryRepository.findById(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));

        RegulationSearchResponse response = fastApiClient.searchRegulations(
                country.getCode(),
                maxResults,
                null,
                null
        );

        tavilyDocumentService.upsertDocuments(country, response != null ? response.documents() : null);

        country.updateStatus(CountryStatus.READY);
        countryRepository.save(country);
        return response;
    }

    private CountryResponse toResponse(Country country) {
        return new CountryResponse(
                country.getId(),
                country.getName(),
                country.getCode(),
                toApiStatus(country.getStatus())
        );
    }

    private void validateCountryRequest(CountryRequest request, boolean isCreate) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Request body is required");
        }
        if (isCreate || hasText(request.name())) {
            if (!hasText(request.name())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
            }
        }
        if (isCreate || hasText(request.code())) {
            if (!hasText(request.code())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "code is required");
            }
        }
        if (isCreate && countryRepository.findByCode(request.code()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Country code already exists: " + request.code());
        }
    }

    private CountryStatus parseStatus(String status, CountryStatus defaultStatus) {
        if (!hasText(status)) {
            return defaultStatus;
        }
        String normalized = status.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "active":
            case "ready":
                return CountryStatus.READY;
            case "inactive":
            case "not_ready":
            case "not-ready":
                return CountryStatus.NOT_READY;
            default:
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported status: " + status);
        }
    }

    private String toApiStatus(CountryStatus status) {
        if (status == null) {
            return null;
        }
        return status == CountryStatus.READY ? "active" : "inactive";
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private boolean isChangingCode(String current, String requested) {
        if (!hasText(requested)) {
            return false;
        }
        return !requested.equalsIgnoreCase(current);
    }
}
