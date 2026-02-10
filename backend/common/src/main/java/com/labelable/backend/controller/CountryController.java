package com.labelable.backend.controller;

import com.labelable.backend.dto.country.CountryResponse;
import com.labelable.backend.dto.fastapi.RegulationSearchResponse;
import com.labelable.backend.dto.country.CountryRequest;
import com.labelable.backend.dto.country.CountryStatusUpdateRequest;
import com.labelable.backend.dto.country.CountryBulkDeleteRequest;
import com.labelable.backend.service.CountryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/admin/countries")
@Tag(name = "Country", description = "국가 관리 API")
public class CountryController {

    private final CountryService countryService;

    public CountryController(CountryService countryService) {
        this.countryService = countryService;
    }

    @GetMapping
    @Operation(summary = "국가 목록 조회", description = "등록된 모든 국가 목록을 조회합니다.")
    public List<CountryResponse> listCountries() {
        return countryService.getCountries();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "국가 생성", description = "국가 정보를 생성합니다.")
    public CountryResponse create(@RequestBody CountryRequest request) {
        return countryService.createCountry(request);
    }

    @PutMapping("/{countryId}")
    @Operation(summary = "국가 수정", description = "국가 이름/코드/상태를 수정합니다.")
    public CountryResponse update(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @RequestBody CountryRequest request) {
        return countryService.updateCountry(countryId, request);
    }

    @PatchMapping("/{countryId}/status")
    @Operation(summary = "국가 상태 변경", description = "국가 상태(active/inactive)를 변경합니다.")
    public CountryResponse updateStatus(
            @Parameter(description = "국가 ID") @PathVariable Long countryId,
            @RequestBody CountryStatusUpdateRequest request) {
        return countryService.updateStatus(countryId, request);
    }

    @DeleteMapping("/{countryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "국가 삭제", description = "해당 국가 및 관련 문서를 삭제합니다.")
    public void delete(
            @Parameter(description = "국가 ID") @PathVariable Long countryId) {
        countryService.deleteCountry(countryId);
    }

    @PostMapping("/bulk-delete")
    @Operation(summary = "국가 일괄 삭제", description = "여러 국가를 일괄 삭제합니다.")
    public int bulkDelete(@RequestBody CountryBulkDeleteRequest request) {
        return countryService.bulkDelete(request != null ? request.ids() : null);
    }

    @PostMapping("/{countryId}/crawl")
    @Operation(summary = "국가 규정 크롤링", description = "FastAPI의 규정 검색 기능을 호출해 해당 국가의 식품 라벨링 규정을 조회합니다.")
    public RegulationSearchResponse crawl(
            @Parameter(description = "국가 ID", example = "1") @PathVariable Long countryId,
            @Parameter(description = "최대 결과 수", example = "10") @RequestParam(name = "maxResults", required = false) Integer maxResults) {
        return countryService.crawlCountry(countryId, maxResults);
    }
}
