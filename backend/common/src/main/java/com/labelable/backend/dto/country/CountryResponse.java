package com.labelable.backend.dto.country;

public record CountryResponse(
        Long id,
        String name,
        String code,
        String status
){ }
