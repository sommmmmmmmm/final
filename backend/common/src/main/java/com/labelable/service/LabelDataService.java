package com.labelable.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.labelable.dto.LabelDataDTO;
import com.labelable.entity.LabelData;
import com.labelable.entity.Project;
import com.labelable.repository.LabelDataRepository;
import com.labelable.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class LabelDataService {

    private final LabelDataRepository labelDataRepository;
    private final ProjectRepository projectRepository;
    private final S3Service s3Service;
    private final ObjectMapper objectMapper;

    /**
     * ⭐ Canonical 데이터를 LabelData로 저장 (섹션 ID 자동 부여)
     */
    @Transactional
    public void saveCanonicalData(Long projectId, Map<String, Object> canonicalResult) {
        try {
            log.info("Canonical 데이터 저장 시작: projectId={}", projectId);
            log.debug("전체 응답 구조: {}", canonicalResult);

            Project project = projectRepository.findById(projectId)
                    .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다."));

            // 1. FastAPI 응답에서 canonical 객체 추출
            Map<String, Object> canonicalMap = extractCanonicalMap(canonicalResult);
            if (canonicalMap == null || canonicalMap.isEmpty()) {
                log.error("Canonical 맵이 비어있습니다: {}", canonicalResult);
                throw new RuntimeException("Canonical 데이터가 비어있습니다.");
            }

            // 2. fields 추출
            Map<String, Object> fields = extractFields(canonicalMap);
            if (fields == null || fields.isEmpty()) {
                log.error("Fields가 비어있습니다: {}", canonicalMap);
                throw new RuntimeException("Fields 데이터가 비어있습니다.");
            }

            log.info("추출된 필드 개수: {}", fields.size());

            // 3. conflicts 추출 (불일치 정보)
            Map<String, Object> conflicts = extractConflicts(canonicalResult);
            Set<String> conflictFieldNames = conflicts != null ? conflicts.keySet() : new HashSet<>();

            // 4. provenance 추출 (데이터 출처)
            Map<String, Object> provenanceMap = extractProvenance(canonicalMap);

            // 5. 기존 데이터 삭제
            labelDataRepository.deleteByProjectId(projectId);
            log.info("기존 LabelData 삭제 완료");

            // 6. 섹션 ID 부여하며 저장
            int sectionIndex = 1;
            List<LabelData> labelDataList = new ArrayList<>();

            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                String fieldName = entry.getKey();
                Object fieldValue = entry.getValue();

                String sectionId = String.format("sec_%03d", sectionIndex++);

                LabelData labelData = LabelData.builder()
                        .sectionId(sectionId)
                        .fieldName(fieldName)
                        .originalValue(convertToString(fieldValue))
                        .category(determineCategory(fieldName))
                        .hasConflict(conflictFieldNames.contains(fieldName))
                        .project(project)
                        .build();

                // Provenance 정보 추가
                if (provenanceMap != null && provenanceMap.containsKey(fieldName)) {
                    try {
                        labelData.setProvenance(objectMapper.writeValueAsString(provenanceMap.get(fieldName)));
                    } catch (Exception e) {
                        log.warn("Provenance 파싱 실패: {}", fieldName, e);
                    }
                }

                labelDataList.add(labelData);
            }

            labelDataRepository.saveAll(labelDataList);
            log.info("LabelData 저장 완료: {} 개 (섹션 ID 부여)", labelDataList.size());

            // 7. JSON 파일 생성 및 S3 업로드
            String jsonContent = objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(createIdMappedJson(labelDataList));
            
            String jsonKey = String.format("canonical-data/project-%d/canonical_%d.json", 
                    projectId, System.currentTimeMillis());
            String jsonPath = s3Service.uploadJsonFile(jsonKey, jsonContent);

            // 8. Project에 JSON 경로 저장
            project.setCanonicalJsonPath(jsonPath);
            
            // PDF 경로도 있으면 저장
            String pdfPath = (String) canonicalResult.get("pdf_report");
            if (pdfPath != null && !pdfPath.isEmpty()) {
                project.setCanonicalPdfPath(pdfPath);
            }
            
            projectRepository.save(project);
            log.info("프로젝트 업데이트 완료: jsonPath={}, pdfPath={}", jsonPath, pdfPath);

        } catch (Exception e) {
            log.error("Canonical 데이터 저장 실패: projectId={}", projectId, e);
            throw new RuntimeException("Canonical 데이터 저장 실패: " + e.getMessage(), e);
        }
    }

    /**
     * Canonical 맵 추출 (응답 구조에 따라 다양하게 처리)
     */
    private Map<String, Object> extractCanonicalMap(Map<String, Object> response) {
        // 패턴 1: { "canonical": { "fields": {...} } }
        if (response.containsKey("canonical")) {
            Object canonical = response.get("canonical");
            if (canonical instanceof Map) {
                return (Map<String, Object>) canonical;
            }
        }
        
        // 패턴 2: { "fields": {...} } (이미 canonical 맵)
        if (response.containsKey("fields")) {
            return response;
        }
        
        // 패턴 3: 최상위가 fields일 수도 있음
        return response;
    }

    /**
     * Fields 추출
     */
    private Map<String, Object> extractFields(Map<String, Object> canonicalMap) {
        Object fieldsObj = canonicalMap.get("fields");
        
        if (fieldsObj instanceof Map) {
            return (Map<String, Object>) fieldsObj;
        }
        
        // fields가 없으면 canonical 맵 자체가 fields일 수 있음
        if (canonicalMap.containsKey("canonical_fields")) {
            Object canonicalFields = canonicalMap.get("canonical_fields");
            if (canonicalFields instanceof Map) {
                return (Map<String, Object>) canonicalFields;
            }
        }
        
        return canonicalMap;
    }

    /**
     * Conflicts 추출
     */
    private Map<String, Object> extractConflicts(Map<String, Object> response) {
        // 패턴 1: { "conflicts": {...} }
        if (response.containsKey("conflicts")) {
            Object conflicts = response.get("conflicts");
            if (conflicts instanceof Map) {
                return (Map<String, Object>) conflicts;
            }
        }
        
        // 패턴 2: { "canonical": { "conflicts": {...} } }
        if (response.containsKey("canonical")) {
            Object canonical = response.get("canonical");
            if (canonical instanceof Map) {
                Map<String, Object> canonicalMap = (Map<String, Object>) canonical;
                if (canonicalMap.containsKey("conflicts")) {
                    Object conflicts = canonicalMap.get("conflicts");
                    if (conflicts instanceof Map) {
                        return (Map<String, Object>) conflicts;
                    }
                }
            }
        }
        
        return new HashMap<>();
    }

    /**
     * Provenance 추출
     */
    private Map<String, Object> extractProvenance(Map<String, Object> canonicalMap) {
        Object provenance = canonicalMap.get("provenance");
        if (provenance instanceof Map) {
            return (Map<String, Object>) provenance;
        }
        return null;
    }

    /**
     * 값을 문자열로 변환
     */
    private String convertToString(Object value) {
        if (value == null) {
            return "";
        }
        
        if (value instanceof String) {
            return (String) value;
        }
        
        if (value instanceof Map || value instanceof List) {
            try {
                return objectMapper.writeValueAsString(value);
            } catch (Exception e) {
                log.warn("JSON 변환 실패, toString() 사용", e);
                return value.toString();
            }
        }
        
        return value.toString();
    }

    /**
     * 카테고리 자동 결정
     */
    private String determineCategory(String fieldName) {
        String lower = fieldName.toLowerCase();
        
        if (lower.contains("name") || lower.contains("title")) {
            return "기본정보";
        } else if (lower.contains("date") || lower.contains("time")) {
            return "일정";
        } else if (lower.contains("price") || lower.contains("cost") || lower.contains("amount")) {
            return "금액";
        } else if (lower.contains("description") || lower.contains("detail")) {
            return "상세정보";
        } else {
            return "기타";
        }
    }

    /**
     * ID가 매핑된 JSON 생성
     */
    private Map<String, Object> createIdMappedJson(List<LabelData> labelDataList) {
        Map<String, Object> result = new LinkedHashMap<>();
        
        List<Map<String, Object>> sections = labelDataList.stream()
                .map(data -> {
                    Map<String, Object> section = new LinkedHashMap<>();
                    section.put("sectionId", data.getSectionId());
                    section.put("fieldName", data.getFieldName());
                    section.put("value", data.getOriginalValue());
                    section.put("category", data.getCategory());
                    section.put("hasConflict", data.getHasConflict());
                    
                    if (data.getProvenance() != null) {
                        try {
                            section.put("provenance", objectMapper.readValue(data.getProvenance(), Map.class));
                        } catch (Exception e) {
                            section.put("provenance", data.getProvenance());
                        }
                    }
                    
                    return section;
                })
                .collect(Collectors.toList());
        
        result.put("sections", sections);
        result.put("totalCount", sections.size());
        
        return result;
    }

    @Transactional(readOnly = true)
    public List<LabelDataDTO.Response> getByProjectId(Long projectId) {
        return labelDataRepository.findByProjectId(projectId).stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public LabelDataDTO.Response getById(Long id) {
        LabelData labelData = labelDataRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("라벨 데이터를 찾을 수 없습니다."));
        return convertToDTO(labelData);
    }

    @Transactional(readOnly = true)
    public LabelDataDTO.Response getBySectionId(String sectionId) {
        LabelData labelData = labelDataRepository.findBySectionId(sectionId)
                .orElseThrow(() -> new RuntimeException("섹션 ID에 해당하는 데이터를 찾을 수 없습니다."));
        return convertToDTO(labelData);
    }

    /**
     * 프로젝트별 라벨 데이터 목록 조회 (ListResponse 형태)
     */
    @Transactional(readOnly = true)
    public LabelDataDTO.ListResponse getProjectLabelData(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다."));

        List<LabelData> labelDataList = labelDataRepository.findByProjectId(projectId);
        List<LabelDataDTO.Response> items = labelDataList.stream()
                .map(this::convertToDTO)
                .collect(java.util.stream.Collectors.toList());

        return LabelDataDTO.ListResponse.builder()
                .projectId(projectId)
                .projectTitle(project.getTitle())
                .totalCount(items.size())
                .items(items)
                .build();
    }

    /**
     * 단일 라벨 데이터 조회 (getLabelData - getById와 동일)
     */
    @Transactional(readOnly = true)
    public LabelDataDTO.Response getLabelData(Long id) {
        return getById(id);
    }

    /**
     * 소스 데이터 조회 (원본 per_source_fields, per_source_provenance)
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getSourceData(Long projectId) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다."));

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("projectId", projectId);
        result.put("projectTitle", project.getTitle());
        result.put("perSourceFields", new java.util.HashMap<>());
        result.put("perSourceProvenance", new java.util.HashMap<>());
        
        return result;
    }

    /**
     * 라벨 데이터 일괄 저장
     */
    @Transactional
    public List<LabelDataDTO.Response> saveLabelDataBatch(
            Long projectId, 
            List<LabelDataDTO.CreateRequest> requests) {
        
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new RuntimeException("프로젝트를 찾을 수 없습니다."));

        List<LabelData> labelDataList = requests.stream()
                .map(req -> LabelData.builder()
                        .fieldName(req.getFieldName())
                        .originalValue(req.getOriginalValue())
                        .translatedValue(req.getTranslatedValue())
                        .category(req.getCategory())
                        .project(project)
                        .build())
                .collect(java.util.stream.Collectors.toList());

        labelDataRepository.saveAll(labelDataList);

        return labelDataList.stream()
                .map(this::convertToDTO)
                .collect(java.util.stream.Collectors.toList());
    }

    private LabelDataDTO.Response convertToDTO(LabelData labelData) {
        LabelDataDTO.Response.ResponseBuilder builder = LabelDataDTO.Response.builder()
                .id(labelData.getId())
                .sectionId(labelData.getSectionId())
                .fieldName(labelData.getFieldName())
                .originalValue(labelData.getOriginalValue())
                .translatedValue(labelData.getTranslatedValue())
                .category(labelData.getCategory())
                .provenance(labelData.getProvenance())
                .tags(labelData.getTags())
                .hasConflict(labelData.getHasConflict())
                .pdfPage(labelData.getPdfPage());

        // pdfLocation JSON 파싱
        if (labelData.getPdfLocation() != null) {
            try {
                Map<String, Object> location = objectMapper.readValue(
                        labelData.getPdfLocation(), 
                        objectMapper.getTypeFactory().constructMapType(Map.class, String.class, Object.class)
                );
                builder.pdfLocation(location);
            } catch (Exception e) {
                log.warn("PDF Location 파싱 실패: {}", labelData.getId(), e);
            }
        }

        return builder.build();
    }
}