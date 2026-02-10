package com.labelable.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class FastApiConfig {

    @Bean("fastApiWebClient")
    public RestClient fastApiRestClient(FastApiProperties properties) {
        // Force HTTP/1.1 to avoid h2c/upgrade issues with FastAPI/uvicorn
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) Duration.ofSeconds(30).toMillis());
        requestFactory.setReadTimeout((int) Duration.ofMinutes(10).toMillis());
        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    if (StringUtils.hasText(properties.getApiKey())) {
                        request.getHeaders().add("X-API-KEY", properties.getApiKey());
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}
