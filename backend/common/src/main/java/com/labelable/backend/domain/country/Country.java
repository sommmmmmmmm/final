package com.labelable.backend.domain.country;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "country", indexes = {
        @Index(name = "idx_country_code", columnList = "code", unique = true)
})
public class Country {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, length = 10, unique = true)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CountryStatus status = CountryStatus.NOT_READY;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Country() {
    }

    public Country(String name, String code) {
        this.name = name;
        this.code = code;
        this.status = CountryStatus.NOT_READY;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCode() {
        return code;
    }

    public CountryStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void updateStatus(CountryStatus status) {
        this.status = status;
    }

    public void updateName(String name) {
        this.name = name;
    }

    public void updateCode(String code) {
        this.code = code;
    }

    public void update(String name, String code, CountryStatus status) {
        if (name != null) {
            this.name = name;
        }
        if (code != null) {
            this.code = code;
        }
        if (status != null) {
            this.status = status;
        }
    }
}
