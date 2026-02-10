package com.labelable.backend.service.storage;

public record StoredFile(byte[] content, String contentType) {
}
