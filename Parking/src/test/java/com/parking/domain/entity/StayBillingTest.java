package com.parking.domain.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RF-56: pay before leaving, with 15 minutes to leave after each payment.
 */
class StayBillingTest {

    private static final Tariff TARIFF = Tariffs.initial();

    private final User operator = User.create("Operator", "operator@parking.com", "hash", Role.OPERATOR);

    private static Instant at(String bogotaLocalDateTime) {
        return LocalDateTime.parse(bogotaLocalDateTime).atZone(Tariffs.BOGOTA).toInstant();
    }

    private VehicleEntry carEnteredAt(String time) {
        return VehicleEntry.register(LicensePlate.of("ABC123"), VehicleType.CAR,
                ParkingSpace.available("C-01", VehicleType.CAR), at(time), operator);
    }

    private VehicleEntry motorcycleEnteredAt(String time) {
        return VehicleEntry.register(LicensePlate.of("ABC12D"), VehicleType.MOTORCYCLE,
                ParkingSpace.available("M-01", VehicleType.MOTORCYCLE), at(time), operator);
    }

    /** Pays what the entry owes at {@code time}, like the payment use case. */
    private Payment pay(VehicleEntry entry, List<Payment> previous, String time) {
        AmountDue due = StayBilling.amountDue(entry, previous, TARIFF, at(time)).orElseThrow();
        if (due.kind() == PaymentKind.STAY && entry.isActive()) {
            entry.chargeStay(due.charge());
        }
        return Payment.register(entry, due, PaymentMethod.CASH, at(time), operator);
    }

    @Test
    void anUnpaidVehicleOwesItsStayUntilNow() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");

        AmountDue due = StayBilling.amountDue(entry, List.of(), TARIFF, at("2026-12-09T10:05:00")).orElseThrow();

        assertThat(due.kind()).isEqualTo(PaymentKind.STAY);
        assertThat(due.chargedFrom()).isEqualTo(at("2026-12-09T08:00:00"));
        assertThat(due.chargedUntil()).isEqualTo(at("2026-12-09T10:05:00"));
        assertThat(due.charge()).isEqualTo(new Charge(RateType.STANDARD, 3000L, 3, false, 9000L));
    }

    @Test
    void theStayKeepsTheMinimumCharge() {
        VehicleEntry entry = motorcycleEnteredAt("2026-12-09T08:00:00");

        AmountDue due = StayBilling.amountDue(entry, List.of(), TARIFF, at("2026-12-09T08:20:00")).orElseThrow();

        assertThat(due.charge()).isEqualTo(new Charge(RateType.STANDARD, 1200L, 1, true, 1500L));
    }

    @Test
    void afterPayingItOwesNothingDuringTheGraceTime() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");
        Payment payment = pay(entry, List.of(), "2026-12-09T10:00:00");

        assertThat(StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T10:10:00"))).isEmpty();
        assertThat(StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T10:15:00"))).isEmpty();
        assertThat(StayBilling.exitDeadline(List.of(payment))).contains(at("2026-12-09T10:15:00"));
    }

    @Test
    void pastTheGraceTimeItPaysEveryStartedHourSinceThePayment() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");
        Payment payment = pay(entry, List.of(), "2026-12-09T10:00:00");

        AmountDue oneHour = StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T10:15:01"))
                .orElseThrow();
        AmountDue twoHours = StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T11:10:00"))
                .orElseThrow();

        assertThat(oneHour.kind()).isEqualTo(PaymentKind.EXTRA);
        assertThat(oneHour.chargedFrom()).isEqualTo(at("2026-12-09T10:00:00"));
        assertThat(oneHour.charge()).isEqualTo(new Charge(RateType.STANDARD, 3000L, 1, false, 3000L));
        assertThat(twoHours.charge()).isEqualTo(new Charge(RateType.STANDARD, 3000L, 2, false, 6000L));
    }

    @Test
    void extraTimeHasNoMinimumCharge() {
        VehicleEntry entry = motorcycleEnteredAt("2026-12-09T08:00:00");
        Payment payment = pay(entry, List.of(), "2026-12-09T10:00:00");

        AmountDue due = StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T10:20:00"))
                .orElseThrow();

        // 1 200 is below the 1 500 minimum, which was already paid with the stay
        assertThat(due.charge()).isEqualTo(new Charge(RateType.STANDARD, 1200L, 1, false, 1200L));
    }

    @Test
    void extraTimeUsesTheRateInForceAtTheEnd() {
        VehicleEntry entry = carEnteredAt("2026-12-09T17:00:00");
        Payment payment = pay(entry, List.of(), "2026-12-09T18:50:00");

        AmountDue due = StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T19:10:00"))
                .orElseThrow();

        assertThat(due.charge()).isEqualTo(new Charge(RateType.NIGHT, 3500L, 1, false, 3500L));
    }

    @Test
    void anExtraPaymentStartsANewGraceTime() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");
        Payment stay = pay(entry, List.of(), "2026-12-09T10:00:00");
        Payment extra = pay(entry, List.of(stay), "2026-12-09T10:30:00");

        assertThat(extra.getKind()).isEqualTo(PaymentKind.EXTRA);
        assertThat(StayBilling.amountDue(entry, List.of(stay, extra), TARIFF, at("2026-12-09T10:40:00"))).isEmpty();
        assertThat(StayBilling.exitDeadline(List.of(stay, extra))).contains(at("2026-12-09T10:45:00"));
        assertThat(StayBilling.lastPayment(List.of(stay, extra))).containsSame(extra);
    }

    @Test
    void aVehicleThatLeftBeforePayingOwesTheChargeOfItsExit() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");
        entry.chargeStay(new Charge(RateType.STANDARD, 3000L, 3, false, 9000L));
        entry.close(at("2026-12-09T10:05:00"), operator);

        AmountDue due = StayBilling.amountDue(entry, List.of(), TARIFF, at("2026-12-09T12:00:00")).orElseThrow();

        assertThat(due.kind()).isEqualTo(PaymentKind.STAY);
        assertThat(due.chargedUntil()).isEqualTo(at("2026-12-09T10:05:00"));
        assertThat(due.amount()).isEqualTo(9000L);
    }

    @Test
    void aVehicleThatPaidAfterLeavingOwesNothing() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");
        entry.chargeStay(new Charge(RateType.STANDARD, 3000L, 3, false, 9000L));
        entry.close(at("2026-12-09T10:05:00"), operator);
        Payment payment = pay(entry, List.of(), "2026-12-09T12:00:00");

        assertThat(StayBilling.amountDue(entry, List.of(payment), TARIFF, at("2026-12-09T15:00:00"))).isEmpty();
    }

    @Test
    void cancelledEntriesAndEntriesClosedBeforeRatesOweNothing() {
        VehicleEntry cancelled = carEnteredAt("2026-12-09T08:00:00");
        cancelled.cancel(at("2026-12-09T08:05:00"));
        VehicleEntry closedWithoutRates = carEnteredAt("2026-12-09T08:00:00");
        closedWithoutRates.close(at("2026-12-09T09:00:00"), operator);

        assertThat(StayBilling.amountDue(cancelled, List.of(), TARIFF, at("2026-12-09T10:00:00"))).isEmpty();
        assertThat(StayBilling.amountDue(closedWithoutRates, List.of(), TARIFF, at("2026-12-09T10:00:00"))).isEmpty();
    }

    @Test
    void theVehicleStatusSaysWhetherItCanLeave() {
        VehicleEntry entry = carEnteredAt("2026-12-09T08:00:00");
        assertThat(VehicleStatus.of(entry, List.of(), TARIFF, at("2026-12-09T09:00:00")).state())
                .isEqualTo(VehicleState.INSIDE);

        Payment payment = pay(entry, List.of(), "2026-12-09T09:00:00");
        VehicleStatus paid = VehicleStatus.of(entry, List.of(payment), TARIFF, at("2026-12-09T09:05:00"));
        assertThat(paid.state()).isEqualTo(VehicleState.READY_TO_LEAVE);
        assertThat(paid.exitDeadline()).isEqualTo(at("2026-12-09T09:15:00"));
        assertThat(paid.amountPaid()).isEqualTo(3000L);

        VehicleStatus late = VehicleStatus.of(entry, List.of(payment), TARIFF, at("2026-12-09T09:20:00"));
        assertThat(late.state()).isEqualTo(VehicleState.INSIDE);
        assertThat(late.amountDue().kind()).isEqualTo(PaymentKind.EXTRA);
    }
}
