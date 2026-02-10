package com.labelable.backend.domain.kb;

import com.labelable.backend.domain.country.Country;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "regulation_kb_version", indexes = {
        @Index(name = "idx_kb_country_version", columnList = "country_id,version")
})
public class RegulationKbVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "country_id")
    private Country country;

    @Column(nullable = false)
    private Integer version;

    @Column(name = "kb_json", nullable = false, columnDefinition = "JSON")
    private String kbJson;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    protected RegulationKbVersion() {
    }

    public RegulationKbVersion(Country country, Integer version, String kbJson) {
        this.country = country;
        this.version = version;
        this.kbJson = kbJson;
    }

    public Long getId() {
        return id;
    }

    public Country getCountry() {
        return country;
    }

    public Integer getVersion() {
        return version;
    }

    public String getKbJson() {
        return kbJson;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
