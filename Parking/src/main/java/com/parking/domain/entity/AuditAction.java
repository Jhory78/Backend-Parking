package com.parking.domain.entity;

/**
 * Operations recorded in the audit log. Only successful operations are recorded, plus failed logins.
 */
public enum AuditAction {
    LOGIN_SUCCEEDED,
    LOGIN_FAILED,
    USER_CREATED,
    USER_UPDATED,
    USER_STATUS_CHANGED,
    SPACE_STATUS_CHANGED,
    VEHICLE_ENTRY_REGISTERED,
    VEHICLE_EXIT_REGISTERED,
    PAYMENT_REGISTERED,
    BACKUP_CREATED,
    BACKUP_DOWNLOADED,
    BACKUP_RESTORED
}
