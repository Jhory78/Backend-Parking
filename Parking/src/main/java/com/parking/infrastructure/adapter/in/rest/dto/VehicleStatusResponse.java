package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.VehicleState;

import java.time.Instant;

/**
 * RF-47: where a vehicle is now. {@code entry.space} is its location and {@code entry.entryTime} when it came in.
 *
 * @param minutesInside   whole minutes since the entry; null unless {@code state} is INSIDE.
 * @param estimatedCharge what it would pay if it left at {@code checkedAt}; null unless {@code state} is INSIDE.
 * @param entry           its latest entry that was not cancelled.
 */
public record VehicleStatusResponse(
        String plate,
        VehicleState state,
        Instant checkedAt,
        Long minutesInside,
        EntryResponse.ChargeSummary estimatedCharge,
        EntryResponse entry
) {
}
