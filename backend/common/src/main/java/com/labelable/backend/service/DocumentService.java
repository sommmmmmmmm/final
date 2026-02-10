package com.labelable.backend.service;

import com.labelable.backend.domain.country.Country;
import com.labelable.backend.domain.country.CountryRepository;
import com.labelable.backend.domain.document.DocumentMatch;
import com.labelable.backend.domain.document.DocumentMatchRepository;
import com.labelable.backend.domain.document.RegulationDocument;
import com.labelable.backend.domain.document.RegulationDocumentRepository;
import com.labelable.backend.domain.document.RegulationDocumentStatus;
import com.labelable.backend.domain.document.TavilyDocumentReviewStatus;
import com.labelable.backend.domain.document.TavilyDocument;
import com.labelable.backend.domain.document.TavilyDocumentRepository;
import com.labelable.backend.dto.document.DocumentDeleteRequest;
import com.labelable.backend.dto.document.DocumentDeleteResponse;
import com.labelable.backend.dto.document.DocumentWithMatchDto;
import com.labelable.backend.dto.document.RegulationDocumentDto;
import com.labelable.backend.service.mapper.DocumentMapper;
import com.labelable.backend.service.storage.StorageService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DocumentService {

    private final CountryRepository countryRepository;
    private final TavilyDocumentRepository tavilyDocumentRepository;
    private final RegulationDocumentRepository regulationDocumentRepository;
    private final DocumentMatchRepository documentMatchRepository;
    private final StorageService storageService;

    public DocumentService(CountryRepository countryRepository,
                           TavilyDocumentRepository tavilyDocumentRepository,
                           RegulationDocumentRepository regulationDocumentRepository,
                           DocumentMatchRepository documentMatchRepository,
                           StorageService storageService) {
        this.countryRepository = countryRepository;
        this.tavilyDocumentRepository = tavilyDocumentRepository;
        this.regulationDocumentRepository = regulationDocumentRepository;
        this.documentMatchRepository = documentMatchRepository;
        this.storageService = storageService;
    }

    public List<DocumentWithMatchDto> getDocumentsWithMatch(Long countryId) {
        if (!countryRepository.existsById(countryId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found");
        }

        List<TavilyDocument> tavilyDocs = tavilyDocumentRepository.findByCountryId(countryId);
        List<RegulationDocument> regulationDocs = regulationDocumentRepository.findByCountryId(countryId);
        List<DocumentMatch> matches = documentMatchRepository.findByTavilyDocumentCountryId(countryId);

        Map<Long, DocumentMatch> matchByTavilyId = matches.stream()
                .collect(Collectors.toMap(m -> m.getTavilyDocument().getId(), Function.identity(), (a, b) -> chooseHigherSimilarity(a, b)));

        Map<Long, RegulationDocument> regByTavily = regulationDocs.stream()
                .filter(r -> r.getTavilyDocument() != null)
                .collect(Collectors.toMap(r -> r.getTavilyDocument().getId(), Function.identity(), (a, b) -> a));

        List<DocumentWithMatchDto> result = new ArrayList<>();
        for (TavilyDocument tavily : tavilyDocs) {
            DocumentMatch match = matchByTavilyId.get(tavily.getId());
            RegulationDocument regulation = match != null ? match.getRegulationDocument() : regByTavily.get(tavily.getId());
            result.add(new DocumentWithMatchDto(
                    DocumentMapper.toDto(tavily),
                    DocumentMapper.toDto(regulation),
                    DocumentMapper.toDto(match),
                    resolveReviewStatus(tavily, regulation)
            ));
        }

        return result;
    }

    public List<DocumentWithMatchDto> getRegulationDocuments(Long countryId) {
        if (!countryRepository.existsById(countryId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found");
        }
        return regulationDocumentRepository.findByCountryId(countryId)
                .stream()
                .map(reg -> new DocumentWithMatchDto(null, DocumentMapper.toDto(reg), null, resolveReviewStatus(null, reg)))
                .toList();
    }

    @Transactional
    public DocumentWithMatchDto createManualDocument(Long countryId, MultipartFile file, String title) {
        Country country = requireCountry(countryId);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is required");
        }
        String storedPath = storageService.store(countryId, file);
        String resolvedTitle = StringUtils.hasText(title) ? title : file.getOriginalFilename();
        RegulationDocument document = new RegulationDocument(country, null, resolvedTitle, storedPath, RegulationDocumentStatus.UPLOADED);
        document.markUploaded(storedPath, resolvedTitle);
        RegulationDocument saved = regulationDocumentRepository.save(document);

        return new DocumentWithMatchDto(null, DocumentMapper.toDto(saved), null, resolveReviewStatus(null, saved));
    }

    public RegulationDocumentDto uploadMissingDocument(Long documentId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is required");
        }

        RegulationDocument document = regulationDocumentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));

        String storedPath = storageService.store(document.getCountry().getId(), file);
        document.markUploaded(storedPath, file.getOriginalFilename());
        regulationDocumentRepository.save(document);

        return DocumentMapper.toDto(document);
    }

    @Transactional
    public DocumentWithMatchDto uploadForTavily(Long countryId, Long tavilyDocumentId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is required");
        }
        Country country = requireCountry(countryId);
        TavilyDocument tavily = tavilyDocumentRepository.findById(tavilyDocumentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tavily document not found: " + tavilyDocumentId));
        if (!Objects.equals(tavily.getCountry().getId(), countryId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document does not belong to country");
        }

        RegulationDocument regulation = regulationDocumentRepository.findFirstByTavilyDocumentId(tavilyDocumentId);
        String storedPath = storageService.store(countryId, file);
        String resolvedTitle = file.getOriginalFilename();

        if (regulation == null) {
            regulation = new RegulationDocument(country, tavily, resolvedTitle, storedPath, RegulationDocumentStatus.UPLOADED);
        }
        regulation.markUploaded(storedPath, resolvedTitle);
        RegulationDocument saved = regulationDocumentRepository.save(regulation);

        return new DocumentWithMatchDto(DocumentMapper.toDto(tavily), DocumentMapper.toDto(saved), null, resolveReviewStatus(tavily, saved));
    }

    @Transactional
    public DocumentWithMatchDto renameDocument(Long countryId, Long documentId, String title) {
        if (!StringUtils.hasText(title)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "title is required");
        }
        RegulationDocument document = regulationDocumentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        if (!Objects.equals(document.getCountry().getId(), countryId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document does not belong to country");
        }
        document.rename(title);
        RegulationDocument saved = regulationDocumentRepository.save(document);
        return new DocumentWithMatchDto(null, DocumentMapper.toDto(saved), null, resolveReviewStatus(null, saved));
    }

    @Transactional
    public void deleteRegulationDocument(Long countryId, Long documentId) {
        RegulationDocument document = regulationDocumentRepository.findById(documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        if (!Objects.equals(document.getCountry().getId(), countryId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document does not belong to country");
        }

        List<DocumentMatch> matches = documentMatchRepository.findByRegulationDocumentIdIn(List.of(documentId));
        if (!matches.isEmpty()) {
            documentMatchRepository.deleteAll(matches);
        }
        regulationDocumentRepository.delete(document);
    }

    @Transactional
    public int bulkDeleteRegulationDocuments(Long countryId, List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ids are required");
        }
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        List<RegulationDocument> documents = regulationDocumentRepository.findAllById(distinct)
                .stream()
                .filter(doc -> Objects.equals(doc.getCountry().getId(), countryId))
                .toList();
        if (documents.isEmpty()) {
            return 0;
        }
        List<Long> regIds = documents.stream().map(RegulationDocument::getId).toList();
        List<DocumentMatch> matches = documentMatchRepository.findByRegulationDocumentIdIn(regIds);
        if (!matches.isEmpty()) {
            documentMatchRepository.deleteAll(matches);
        }
        regulationDocumentRepository.deleteAll(documents);
        return documents.size();
    }

    @Transactional
    public void deleteTavilyDocument(Long countryId, Long tavilyDocumentId) {
        TavilyDocument document = tavilyDocumentRepository.findById(tavilyDocumentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found"));
        if (!Objects.equals(document.getCountry().getId(), countryId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document does not belong to country");
        }
        List<DocumentMatch> matches = documentMatchRepository.findByTavilyDocumentIdIn(List.of(tavilyDocumentId));
        if (!matches.isEmpty()) {
            documentMatchRepository.deleteAll(matches);
        }
        List<RegulationDocument> linkedRegDocs = regulationDocumentRepository.findByTavilyDocumentIdIn(List.of(tavilyDocumentId));
        if (!linkedRegDocs.isEmpty()) {
            linkedRegDocs.forEach(RegulationDocument::detachTavilyDocument);
            regulationDocumentRepository.saveAll(linkedRegDocs);
        }
        tavilyDocumentRepository.delete(document);
    }

    @Transactional
    public DocumentDeleteResponse deleteDocuments(DocumentDeleteRequest request) {
        if (request == null || (CollectionUtils.isEmpty(request.tavilyDocIds()) && CollectionUtils.isEmpty(request.regulationDocIds()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No document ids provided");
        }

        List<Long> tavilyIds = distinctIds(request.tavilyDocIds());
        List<Long> regulationIds = distinctIds(request.regulationDocIds());

        int deletedMatches = 0;
        int deletedRegDocs = 0;
        int deletedTavilyDocs = 0;

        if (!regulationIds.isEmpty()) {
            List<DocumentMatch> regMatches = documentMatchRepository.findByRegulationDocumentIdIn(regulationIds);
            if (!regMatches.isEmpty()) {
                deletedMatches += regMatches.size();
                documentMatchRepository.deleteAll(regMatches);
            }

            List<RegulationDocument> regDocs = regulationDocumentRepository.findAllById(regulationIds);
            if (!regDocs.isEmpty()) {
                deletedRegDocs = regDocs.size();
                regulationDocumentRepository.deleteAll(regDocs);
            }
        }

        if (!tavilyIds.isEmpty()) {
            List<DocumentMatch> tavilyMatches = documentMatchRepository.findByTavilyDocumentIdIn(tavilyIds);
            if (!tavilyMatches.isEmpty()) {
                deletedMatches += tavilyMatches.size();
                documentMatchRepository.deleteAll(tavilyMatches);
            }

            List<RegulationDocument> linkedRegDocs = regulationDocumentRepository.findByTavilyDocumentIdIn(tavilyIds);
            if (!linkedRegDocs.isEmpty()) {
                linkedRegDocs.forEach(RegulationDocument::detachTavilyDocument);
                regulationDocumentRepository.saveAll(linkedRegDocs);
            }

            List<TavilyDocument> tavilyDocs = tavilyDocumentRepository.findByIdIn(tavilyIds);
            if (!tavilyDocs.isEmpty()) {
                deletedTavilyDocs = tavilyDocs.size();
                tavilyDocumentRepository.deleteAll(tavilyDocs);
            }
        }

        return new DocumentDeleteResponse(deletedTavilyDocs, deletedRegDocs, deletedMatches);
    }

    private String resolveApprovalStatus(TavilyDocument tavily, RegulationDocument regulation) {
        if (tavily != null && tavily.getReviewStatus() == TavilyDocumentReviewStatus.REJECTED) {
            return "rejected";
        }
        if (regulation != null) {
            RegulationDocumentStatus status = regulation.getStatus();
            boolean uploaded = status == RegulationDocumentStatus.UPLOADED || status == RegulationDocumentStatus.EXISTING;
            if (uploaded || StringUtils.hasText(regulation.getS3Path())) {
                return "approved";
            }
        }
        if (tavily != null) {
            return "pending";
        }
        if (regulation != null) {
            return "approved";
        }
        return "pending";
    }

    private DocumentMatch chooseHigherSimilarity(DocumentMatch a, DocumentMatch b) {
        if (a.getSimilarity() == null) {
            return b;
        }
        if (b.getSimilarity() == null) {
            return a;
        }
        return a.getSimilarity() >= b.getSimilarity() ? a : b;
    }

    private List<Long> distinctIds(List<Long> ids) {
        if (CollectionUtils.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private Country requireCountry(Long countryId) {
        return countryRepository.findById(countryId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Country not found"));
    }

    private String resolveReviewStatus(TavilyDocument tavily, RegulationDocument regulation) {
        if (tavily != null && tavily.getReviewStatus() == TavilyDocumentReviewStatus.REJECTED) {
            return "rejected";
        }
        if (regulation != null && StringUtils.hasText(regulation.getS3Path())) {
            try {
                if (storageService.exists(regulation.getS3Path())) {
                    return "approved";
                }
            } catch (Exception ex) {
                // If S3 check fails, fall through to pending to avoid false approval
                return "pending";
            }
        }
        return "pending";
    }
}
