package com.parking.domain.entity;

import java.time.Instant;

/**
 * Page of the entry history to read (RF-10, RF-46). Every filter is optional and they add up.
 *
 * @param plate       normalized part of a plate; null for any plate.
 * @param vehicleType null for both types.
 * @param status      null for any status.
 * @param from        earliest entry time, inclusive; null for no limit.
 * @param to          latest entry time, exclusive; null for no limit.
 * @param page        zero-based.
 */
public record EntryHistoryQuery(String plate, VehicleType vehicleType, EntryStatus status, Instant from, Instant to,
                                int page, int size) {

    public EntryHistoryQuery withPlate(String newPlate) {
        return new EntryHistoryQuery(newPlate, vehicleType, status, from, to, page, size);
    }
}
