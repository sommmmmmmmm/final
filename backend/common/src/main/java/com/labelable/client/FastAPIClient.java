package com.labelable.client;

import com.labelable.exception.FastAPIException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Component
@RequiredArgsConstructor
public class FastAPIClient {

    private final RestTemplate restTemplate;

    @Value("${fastapi.base-url}")
    private String fastApiBaseUrl;

    /**
     * POST 요청
     */
    public <T> T post(String endpoint, Object request, Class<T> responseType) {
        try {
            String url = fastApiBaseUrl + endpoint;
            log.info("FastAPI 호출: {} with body: {}", url, request);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Object> entity = new HttpEntity<>(request, headers);

            ResponseEntity<T> response = restTemplate.exchange(
                    url, HttpMethod.POST, entity, responseType);

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("FastAPI 응답 성공: {}", response.getStatusCode());
                return response.getBody();
            } else {
                String errorMsg = String.format(
                    "FastAPI 요청 실패: status=%s, body=%s", 
                    response.getStatusCode(), 
                    response.getBody()
                );
                log.error(errorMsg);
                throw new FastAPIException(errorMsg);
            }
        } catch (ResourceAccessException e) {
            log.error("FastAPI 연결 실패 (타임아웃 가능성): {}", endpoint, e);
            throw new FastAPIException("FastAPI 서버 연결 실패: " + e.getMessage(), e);
        } catch (HttpClientErrorException | HttpServerErrorException e) {
            log.error("FastAPI HTTP 에러: status={}, body={}", 
                e.getStatusCode(), e.getResponseBodyAsString());
            throw new FastAPIException(
                "FastAPI 에러: " + e.getStatusCode() + " - " + e.getResponseBodyAsString(), 
                e
            );
        } catch (Exception e) {
            log.error("FastAPI POST 요청 실패: {}", endpoint, e);
            throw new FastAPIException("FastAPI 호출 실패: " + e.getMessage(), e);
    }
}

    /**
     * GET 요청
     */
    public <T> T get(String endpoint, Class<T> responseType) {
        try {
            String url = fastApiBaseUrl + endpoint;
            ResponseEntity<T> response = restTemplate.getForEntity(url, responseType);

            if (response.getStatusCode().is2xxSuccessful()) {
                return response.getBody();
            } else {
                throw new FastAPIException("FastAPI 요청 실패: " + response.getStatusCode());
            }
        } catch (Exception e) {
            log.error("FastAPI GET 요청 실패: {}", endpoint, e);
            throw new FastAPIException("FastAPI 호출 실패: " + e.getMessage(), e);
        }
    }
}