package com.parking.domain.entity;

public enum EntryStatus {
    /** The vehicle is inside. */
    ACTIVE,
    /** The vehicle already left; the stay has a charge. */
    CLOSED,
    /** Registered by mistake (e.g. a misread plate): no charge, and its space was freed at once. */
    CANCELLED
}
