package com.parking.domain.entity;

import java.time.Duration;
import java.time.Instant;

/**
 * Current status of a vehicle by plate (RF-47): its latest entry that was not cancelled.
 *
 * @param entry           the latest entry; its space is where the vehicle is (or was).
 * @param payment         the payment of {@code entry}, or null when it was not paid.
 * @param estimatedCharge what it would pay if it left at {@code checkedAt}; null unless {@link VehicleState#INSIDE}.
 * @param checkedAt       when the status was read.
 */
public record VehicleStatus(VehicleState state, VehicleEntry entry, Payment payment, Charge estimatedCharge,
                            Instant checkedAt) {

    public static VehicleStatus of(VehicleEntry entry, Payment payment, Tariff tariff, Instant now) {
        if (entry.isActive()) {
            Instant exitIfNow = now.isBefore(entry.getEntryTime()) ? entry.getEntryTime() : now;
            return new VehicleStatus(VehicleState.INSIDE, entry, null,
                    tariff.charge(entry.getVehicleType(), entry.getEntryTime(), exitIfNow), now);
        }
        VehicleState state = PaymentStatus.of(entry, payment) == PaymentStatus.PENDING
                ? VehicleState.AWAITING_PAYMENT
                : VehicleState.LEFT;
        return new VehicleStatus(state, entry, payment, null, now);
    }

    /** Whole minutes since the entry; null unless the vehicle is inside. */
    public Long minutesInside() {
        if (state != VehicleState.INSIDE) {
            return null;
        }
        return Math.max(0, Duration.between(entry.getEntryTime(), checkedAt).toMinutes());
    }
}
