package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.PaymentKind;
import com.parking.domain.entity.PaymentMethod;

import java.time.Instant;

/**
 * @param kind         RF-56: the stay, or extra time after the grace time.
 * @param chargedFrom  start of the time this payment covers: the entry, or the previous payment.
 * @param chargedUntil end of the time this payment covers: the payment, or the exit before RF-56.
 * @param amount       whole Colombian pesos.
 * @param exitDeadline RF-56: until when the vehicle can leave without paying more; null once it left or when the
 *                     payment was voided.
 * @param voided     true when the payment was voided (RF-32): it no longer counts and the entry can be paid again.
 * @param voidedAt   null while the payment is valid; the same for {@code voidedBy} and {@code voidReason}.
 */
public record PaymentResponse(
        Long id,
        Long entryId,
        String plate,
        PaymentKind kind,
        Instant chargedFrom,
        Instant chargedUntil,
        long amount,
        PaymentMethod method,
        Instant paidAt,
        Instant exitDeadline,
        EntryResponse.Operator registeredBy,
        boolean voided,
        Instant voidedAt,
        EntryResponse.Operator voidedBy,
        String voidReason
) {
}
