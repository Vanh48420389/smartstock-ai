package com.smartstock.module.ai.entity;

/**
 * Lifecycle states of an AI Vision invoice scan stored in {@code ai_scan_logs}.
 */
public enum AiScanStatus {
    PROCESSING,
    EXTRACTED,
    CONFIRMED,
    REJECTED,
    FAILED
}
