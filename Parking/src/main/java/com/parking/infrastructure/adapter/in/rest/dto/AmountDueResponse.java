package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.PaymentKind;

import java.time.Instant;

/**
 * RF-56: what a vehicle has to pay before leaving.
 *
 * @param kind         the whole stay, or the extra time after the last payment.
 * @param chargedFrom  the entry, or the last payment.
 * @param chargedUntil now while the vehicle is inside, or its exit.
 */
public record AmountDueResponse(
        PaymentKind kind,
        Instant chargedFrom,
        Instant chargedUntil,
        EntryResponse.ChargeSummary charge
) {
}
