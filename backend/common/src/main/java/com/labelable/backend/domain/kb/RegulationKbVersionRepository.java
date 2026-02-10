package com.labelable.backend.domain.kb;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RegulationKbVersionRepository extends JpaRepository<RegulationKbVersion, Long> {
    Optional<RegulationKbVersion> findFirstByCountryIdOrderByVersionDesc(Long countryId);

    List<RegulationKbVersion> findByCountryIdOrderByVersionDesc(Long countryId);

    long deleteByCountryId(Long countryId);
}
