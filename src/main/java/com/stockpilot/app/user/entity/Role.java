package com.stockpilot.app.user.entity;

/**
 * Application roles. Authorities are derived as {@code ROLE_<name>} so Spring
 * Security's {@code hasRole(...)} expressions and {@code @PreAuthorize} work
 * directly against these values.
 */
public enum Role {
    ADMIN,
    WAREHOUSE_MANAGER,
    SALES_MANAGER,
    SUPPLIER
}
