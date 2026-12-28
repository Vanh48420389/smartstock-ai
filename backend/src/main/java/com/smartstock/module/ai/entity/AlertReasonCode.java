package com.smartstock.module.ai.entity;

/**
 * Root-cause reason codes explaining why a product triggered a low-stock alert.
 */
public enum AlertReasonCode {
    OUT_OF_STOCK,
    SALES_SPIKE,
    PROJECTED_STOCKOUT,
    BELOW_THRESHOLD_STEADY,
    SLOW_MOVING_LOW_STOCK
}
