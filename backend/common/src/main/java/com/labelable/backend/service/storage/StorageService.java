package com.labelable.backend.service.storage;

import org.springframework.web.multipart.MultipartFile;

public interface StorageService {
    /**
     * Stores the given file and returns the resolved object path (S3 key or local path).
     */
    String store(Long countryId, MultipartFile file);

    /**
     * Checks whether a stored object exists.
     */
    boolean exists(String path);

    /**
     * Loads a stored file by its object path (e.g., S3 key) into memory.
     */
    StoredFile load(String path);
}
