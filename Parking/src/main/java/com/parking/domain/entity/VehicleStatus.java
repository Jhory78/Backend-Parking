package com.parking.domain.entity;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * Current status of a vehicle by plate (RF-47): its latest entry that was not cancelled.
 *
 * @param entry         the latest entry; its space is where the vehicle is (or was).
 * @param validPayments payments of {@code entry} that were not voided; empty when it was not paid.
 * @param amountDue     what it has to pay at {@code checkedAt} to leave (RF-56); null when it owes nothing.
 * @param exitDeadline  until when it can leave without paying more; null unless {@link VehicleState#READY_TO_LEAVE}.
 * @param checkedAt     when the status was read.
 */
public record VehicleStatus(VehicleState state, VehicleEntry entry, List<Payment> validPayments,
                            AmountDue amountDue, Instant exitDeadline, Instant checkedAt) {

    public VehicleStatus {
        validPayments = List.copyOf(validPayments);
    }

    public static VehicleStatus of(VehicleEntry entry, Collection<Payment> validPayments, Tariff tariff, Instant now) {
        List<Payment> payments = List.copyOf(validPayments);
        AmountDue amountDue = StayBilling.amountDue(entry, payments, tariff, now).orElse(null);

        if (entry.isActive()) {
            if (amountDue != null) {
                return new VehicleStatus(VehicleState.INSIDE, entry, payments, amountDue, null, now);
            }
            return new VehicleStatus(VehicleState.READY_TO_LEAVE, entry, payments, null,
                    StayBilling.exitDeadline(payments).orElse(null), now);
        }
        VehicleState state = amountDue != null ? VehicleState.AWAITING_PAYMENT : VehicleState.LEFT;
        return new VehicleStatus(state, entry, payments, amountDue, null, now);
    }

    /** The last valid payment, or null when it was not paid. */
    public Payment payment() {
        return StayBilling.lastPayment(validPayments).orElse(null);
    }

    /** Sum of the valid payments, in whole Colombian pesos. */
    public long amountPaid() {
        return validPayments.stream().mapToLong(Payment::getAmount).sum();
    }

    /** Whole minutes since the entry; null once the vehicle left. */
    public Long minutesInside() {
        if (!entry.isActive()) {
            return null;
        }
        return Math.max(0, Duration.between(entry.getEntryTime(), checkedAt).toMinutes());
    }
}
