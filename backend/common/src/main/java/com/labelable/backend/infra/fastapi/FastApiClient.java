package com.labelable.backend.infra.fastapi;

import com.labelable.backend.dto.fastapi.CollectionStatsResponse;
import com.labelable.backend.dto.fastapi.DocumentUploadResponse;
import com.labelable.backend.dto.fastapi.FastApiHealthResponse;
import com.labelable.backend.dto.fastapi.RegulationSearchResponse;
import com.labelable.backend.dto.fastapi.VectorSearchResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface FastApiClient {

    RegulationSearchResponse searchRegulations(String country,
                                               Integer maxResults,
                                               String searchDepth,
                                               Boolean useLlmOptimization);

    DocumentUploadResponse uploadDocuments(String countryCode, List<MultipartFile> files);

    VectorSearchResponse searchKnowledgeBase(String countryCode, String query, Integer topK, Boolean withAnswer);

    CollectionStatsResponse getCollectionStats();

    FastApiHealthResponse health();
}
