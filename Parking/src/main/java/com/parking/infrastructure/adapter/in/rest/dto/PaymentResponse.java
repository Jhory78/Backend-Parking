package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.PaymentMethod;

import java.time.Instant;

/**
 * @param amount whole Colombian pesos.
 */
public record PaymentResponse(
        Long id,
        Long entryId,
        String plate,
        long amount,
        PaymentMethod method,
        Instant paidAt,
        EntryResponse.Operator registeredBy
) {
}
