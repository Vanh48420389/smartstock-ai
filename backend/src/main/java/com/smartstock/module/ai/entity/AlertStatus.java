package com.smartstock.module.ai.entity;

/**
 * Resolution workflow status for persisted AI stock alerts.
 */
public enum AlertStatus {
    OPEN,
    ACKNOWLEDGED,
    ORDERED,
    DISMISSED
}
