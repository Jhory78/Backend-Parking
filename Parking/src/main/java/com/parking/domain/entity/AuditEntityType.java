package com.parking.domain.entity;

/**
 * Kind of record an audit entry refers to.
 */
public enum AuditEntityType {
    USER,
    PARKING_SPACE,
    VEHICLE_ENTRY,
    PAYMENT,
    BACKUP,
    /** Rates, night range and minimum charge; entityId says which part (e.g. CAR, NIGHT_RANGE). */
    TARIFF,
    /** entityId is the date, YYYY-MM-DD. */
    HOLIDAY,
    /** RF-53: entityId is the id of the closing. */
    SHIFT_CLOSURE
}
