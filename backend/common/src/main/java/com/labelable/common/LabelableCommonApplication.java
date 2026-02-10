package com.labelable.common;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = "com.labelable")
@ConfigurationPropertiesScan("com.labelable")
@EntityScan(basePackages = { "com.labelable.backend.domain", "com.labelable.entity" })
@EnableJpaRepositories(basePackages = { "com.labelable.backend.domain", "com.labelable.repository" })
public class LabelableCommonApplication {

    public static void main(String[] args) {
        SpringApplication.run(LabelableCommonApplication.class, args);
    }
}
