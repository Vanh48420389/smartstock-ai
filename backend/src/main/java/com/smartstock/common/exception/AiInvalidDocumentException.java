package com.smartstock.common.exception;

/**
 * Thrown when Vision AI determines an uploaded file is not a valid readable invoice,
 * carrying the persisted scan log identifier and terminal failure status for the 422 payload.
 */
public class AiInvalidDocumentException extends BusinessException {

    private final Long scanLogId;
    private final String scanStatus;

    public AiInvalidDocumentException(Long scanLogId, String scanStatus, String message) {
        super(ErrorCode.AI_INVALID_DOCUMENT, message);
        this.scanLogId = scanLogId;
        this.scanStatus = scanStatus;
    }

    public Long getScanLogId() {
        return scanLogId;
    }

    public String getScanStatus() {
        return scanStatus;
    }
}
