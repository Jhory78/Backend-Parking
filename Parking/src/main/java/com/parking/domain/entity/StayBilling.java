package com.parking.domain.entity;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/**
 * Pay before leaving (RF-56). Rules agreed with the team:
 * <ul>
 *     <li>The vehicle pays while it is still inside; the exit is allowed only after the payment.</li>
 *     <li>After paying it has {@link #EXIT_GRACE} to leave. Past that time it pays every started hour since the
 *     payment, at the rate in force at that moment and without the minimum charge, and gets a new grace time.</li>
 *     <li>When the payment is voided (RF-32) the vehicle has to pay again, recalculated at the new payment.</li>
 * </ul>
 * Entries closed before this rule (exit first, payment later) still pay the charge calculated at their exit.
 */
public final class StayBilling {

    public static final Duration EXIT_GRACE = Duration.ofMinutes(15);

    private StayBilling() {
    }

    /**
     * @param validPayments payments of {@code entry} that were not voided.
     * @return what has to be paid at {@code now}; empty when nothing is owed.
     */
    public static Optional<AmountDue> amountDue(VehicleEntry entry, Collection<Payment> validPayments, Tariff tariff,
                                                Instant now) {
        if (entry.getStatus() == EntryStatus.CANCELLED) {
            return Optional.empty();
        }
        Instant until = entry.isActive() ? latest(now, entry.getEntryTime()) : entry.getExitTime();

        Optional<Instant> lastPayment = lastPaidAt(validPayments);
        if (lastPayment.isEmpty()) {
            if (entry.isActive()) {
                return Optional.of(new AmountDue(PaymentKind.STAY, entry.getEntryTime(), until,
                        tariff.charge(entry.getVehicleType(), entry.getEntryTime(), until)));
            }
            // It left without paying (before RF-56); entries closed before rates existed owe nothing
            return Optional.ofNullable(entry.getCharge())
                    .map(charge -> new AmountDue(PaymentKind.STAY, entry.getEntryTime(), until, charge));
        }

        Instant paidAt = lastPayment.get();
        if (!until.isAfter(paidAt.plus(EXIT_GRACE))) {
            return Optional.empty();
        }
        return Optional.of(new AmountDue(PaymentKind.EXTRA, paidAt, until,
                tariff.extraCharge(entry.getVehicleType(), paidAt, until)));
    }

    /** Until when the vehicle can leave without paying more; empty when it has not paid. */
    public static Optional<Instant> exitDeadline(Collection<Payment> validPayments) {
        return lastPaidAt(validPayments).map(paidAt -> paidAt.plus(EXIT_GRACE));
    }

    /** The payment made last, which is the only one that can be voided. */
    public static Optional<Payment> lastPayment(Collection<Payment> validPayments) {
        return validPayments.stream()
                .max(Comparator.comparing(Payment::getPaidAt).thenComparing(Payment::getId,
                        Comparator.nullsLast(Comparator.naturalOrder())));
    }

    private static Optional<Instant> lastPaidAt(Collection<Payment> validPayments) {
        return lastPayment(validPayments).map(Payment::getPaidAt);
    }

    private static Instant latest(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }
}
