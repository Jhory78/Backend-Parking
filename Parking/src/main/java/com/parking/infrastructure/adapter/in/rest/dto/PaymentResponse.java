package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.PaymentMethod;

import java.time.Instant;

/**
 * @param amount     whole Colombian pesos.
 * @param voided     true when the payment was voided (RF-32): it no longer counts and the entry can be paid again.
 * @param voidedAt   null while the payment is valid; the same for {@code voidedBy} and {@code voidReason}.
 */
public record PaymentResponse(
        Long id,
        Long entryId,
        String plate,
        long amount,
        PaymentMethod method,
        Instant paidAt,
        EntryResponse.Operator registeredBy,
        boolean voided,
        Instant voidedAt,
        EntryResponse.Operator voidedBy,
        String voidReason
) {
}
