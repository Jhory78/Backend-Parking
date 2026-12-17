package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.VehicleState;

import java.time.Instant;

/**
 * RF-47: where a vehicle is now. {@code entry.space} is its location and {@code entry.entryTime} when it came in.
 *
 * @param minutesInside whole minutes since the entry; null once the vehicle left.
 * @param amountDue     RF-56: what it has to pay at {@code checkedAt} before leaving; null when it owes nothing.
 * @param amountPaid    sum of the valid payments of the entry, in whole Colombian pesos.
 * @param exitDeadline  RF-56: until when it can leave without paying more; null unless {@code state} is
 *                      READY_TO_LEAVE.
 * @param entry         its latest entry that was not cancelled.
 */
public record VehicleStatusResponse(
        String plate,
        VehicleState state,
        Instant checkedAt,
        Long minutesInside,
        AmountDueResponse amountDue,
        long amountPaid,
        Instant exitDeadline,
        EntryResponse entry
) {
}
