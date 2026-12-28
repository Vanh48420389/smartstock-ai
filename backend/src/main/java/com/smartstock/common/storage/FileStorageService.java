package com.smartstock.common.storage;

/**
 * Abstraction for storing and retrieving uploaded invoice images across local volumes or cloud object storage.
 */
public interface FileStorageService {

    /**
     * Stores raw file content under a generated safe filename with the given extension and returns the relative storage path.
     */
    String store(byte[] content, String extension);

    /**
     * Loads previously stored bytes identified by {@code storagePath}.
     */
    byte[] load(String storagePath);

    /**
     * Deletes the file identified by {@code storagePath} if it exists.
     */
    void deleteIfExists(String storagePath);
}
