package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.PaymentKind;
import com.parking.domain.entity.PaymentMethod;
import com.parking.domain.entity.PaymentStatus;
import com.parking.domain.entity.RateType;
import com.parking.domain.entity.VehicleType;

import java.time.Instant;

/**
 * @param exitTime        null while the vehicle is inside.
 * @param durationMinutes whole minutes of the stay; null while the vehicle is inside.
 * @param registeredBy    null in the entries stored before this was recorded.
 * @param charge          RF-29: charge of the stay, set when it is paid (RF-56). Null while the vehicle has not paid,
 *                        and in the entries closed before rates existed.
 * @param paymentStatus   RF-30: NO_CHARGE when {@code charge} is null, otherwise PENDING or PAID.
 * @param payment         the last valid payment; null unless {@code paymentStatus} is PAID.
 * @param amountPaid      RF-56: sum of the valid payments (stay and extra time); null when it was not paid.
 */
public record EntryResponse(
        Long id,
        String plate,
        VehicleType vehicleType,
        AssignedSpace space,
        Instant entryTime,
        Instant exitTime,
        Long durationMinutes,
        EntryStatus status,
        Operator registeredBy,
        ChargeSummary charge,
        PaymentStatus paymentStatus,
        PaymentSummary payment,
        Long amountPaid
) {

    public record AssignedSpace(Long id, String code) {
    }

    public record Operator(Long id, String name) {
    }

    /**
     * Amounts in whole Colombian pesos.
     *
     * @param billedHours    every started hour counts as a whole one.
     * @param minimumApplied true when {@code amount} is the minimum charge.
     */
    public record ChargeSummary(RateType rateType, long hourlyRate, int billedHours, boolean minimumApplied,
                                long amount) {
    }

    /** @param kind RF-56: the stay, or extra time after the grace time. */
    public record PaymentSummary(Long id, PaymentKind kind, long amount, PaymentMethod method, Instant paidAt,
                                 Operator registeredBy) {
    }
}
