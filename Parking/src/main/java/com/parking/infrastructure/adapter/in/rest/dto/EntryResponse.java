package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.PaymentMethod;
import com.parking.domain.entity.PaymentStatus;
import com.parking.domain.entity.RateType;
import com.parking.domain.entity.VehicleType;

import java.time.Instant;

/**
 * @param exitTime        null while the vehicle is inside.
 * @param durationMinutes whole minutes of the stay; null while the vehicle is inside.
 * @param registeredBy    null in the entries stored before this was recorded.
 * @param charge          RF-29: summary of what to pay. Null while the vehicle is inside, and in the
 *                        entries closed before rates existed.
 * @param paymentStatus   RF-30: NO_CHARGE when {@code charge} is null, otherwise PENDING or PAID.
 * @param payment         null unless {@code paymentStatus} is PAID.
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
        PaymentSummary payment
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

    /** The amount paid is always {@code charge.amount}. */
    public record PaymentSummary(Long id, PaymentMethod method, Instant paidAt, Operator registeredBy) {
    }
}
