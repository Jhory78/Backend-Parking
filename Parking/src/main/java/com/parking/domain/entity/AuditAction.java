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
    VEHICLE_ENTRY_CANCELLED,
    PAYMENT_REGISTERED,
    PAYMENT_VOIDED,
    RATES_UPDATED,
    NIGHT_RANGE_UPDATED,
    MINIMUM_CHARGE_UPDATED,
    HOLIDAY_ADDED,
    HOLIDAY_REMOVED,
    BACKUP_CREATED,
    BACKUP_DOWNLOADED,
    BACKUP_RESTORED,
    /** RF-53 */
    SHIFT_CLOSED
}
