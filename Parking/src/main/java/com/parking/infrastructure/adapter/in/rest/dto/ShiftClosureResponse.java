package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.shift.ShiftSummary;

import java.time.Instant;

/**
 * A shift closing (RF-53). The totals were frozen when it was closed. Amounts in whole Colombian pesos.
 *
 * @param cashAmount     expected cash: the cash payments of the shift.
 * @param cashCounted    cash the operator declared; null when not declared.
 * @param cashDifference {@code cashCounted - cashAmount}: negative when money is missing; null when not declared.
 * @param detail         the movements and payments of the shift; null in lists.
 */
public record ShiftClosureResponse(
        Long id,
        EntryResponse.Operator operator,
        Instant startedAt,
        Instant closedAt,
        int entries,
        int exits,
        int cancelledEntries,
        int payments,
        long totalAmount,
        long cashAmount,
        long cardAmount,
        long transferAmount,
        int voidedPayments,
        long voidedAmount,
        Long cashCounted,
        Long cashDifference,
        String notes,
        ShiftSummary detail
) {
}
