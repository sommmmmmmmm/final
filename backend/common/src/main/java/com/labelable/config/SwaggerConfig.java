package com.labelable.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class SwaggerConfig {

    @Bean
    public OpenAPI openAPI() {
        // Security Scheme 정의
        SecurityScheme securityScheme = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .in(SecurityScheme.In.HEADER)  // 👈 이거 추가
                .name("Authorization")          // 👈 이거 추가
                .description("JWT 토큰을 입력하세요 (Bearer 제외)");

        // Security Requirement 정의
        SecurityRequirement securityRequirement = new SecurityRequirement()
                .addList("Bearer Authentication");  // 👈 이름 통일

        return new OpenAPI()
                .info(new Info()
                        .title("labelable API")
                        .description("수출용 라벨 규격 진단 시스템 API")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("labelable Team")
                                .email("contact@labelable.com")))
                .servers(List.of(
                        new Server()
                                .url("http://localhost:8080")
                                .description("Local Development Server")))
                .components(new Components()
                        .addSecuritySchemes("Bearer Authentication", securityScheme))  // 👈 이름 통일
                .addSecurityItem(securityRequirement);
    }
}