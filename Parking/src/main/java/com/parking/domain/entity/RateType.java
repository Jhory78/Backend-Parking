package com.parking.domain.entity;

/**
 * Which hourly rate applies to a stay (RF-27). Chosen by the exit time: a holiday wins over the night.
 */
public enum RateType {
    STANDARD,
    NIGHT,
    HOLIDAY
}
