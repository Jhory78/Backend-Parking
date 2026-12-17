package com.parking.domain.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VehicleEntryTest {

    private static final Instant ENTRY_TIME = Instant.parse("2026-10-14T15:30:00Z");
    private static final LicensePlate PLATE = LicensePlate.of("ABC123");

    private final ParkingSpace carSpace = ParkingSpace.available("C-01", VehicleType.CAR);
    private final User operator = User.create("Operator", "operator@parking.com", "hash", Role.OPERATOR);

    @Test
    void newEntryRecordsWhoRegisteredIt() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);

        assertThat(entry.getRegisteredBy()).isSameAs(operator);
    }

    @Test
    void newEntryIsActive() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);

        assertThat(entry.isActive()).isTrue();
        assertThat(entry.getStatus()).isEqualTo(EntryStatus.ACTIVE);
        assertThat(entry.getPlate()).isEqualTo("ABC123");
        assertThat(entry.getEntryTime()).isEqualTo(ENTRY_TIME);
        assertThat(entry.getExitTime()).isNull();
        assertThat(entry.durationMinutes()).isNull();
    }

    @Test
    void closingSetsTheExitTimeDurationAndWhoRegisteredIt() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);

        entry.close(ENTRY_TIME.plusSeconds(95 * 60 + 59), operator);

        assertThat(entry.getStatus()).isEqualTo(EntryStatus.CLOSED);
        assertThat(entry.getExitTime()).isEqualTo(Instant.parse("2026-10-14T17:05:59Z"));
        assertThat(entry.durationMinutes()).isEqualTo(95L);
        assertThat(entry.getExitRegisteredBy()).isSameAs(operator);
    }

    @Test
    void theStayIsChargedWhenItIsPaidWhileStillInside() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);
        Charge charge = new Charge(RateType.STANDARD, 3000L, 2, false, 6000L);

        entry.chargeStay(charge);
        entry.close(ENTRY_TIME.plusSeconds(100 * 60), operator);

        assertThat(entry.getCharge()).isEqualTo(charge);
    }

    @Test
    void aVoidedStayPaymentClearsTheChargeOnlyWhileInside() {
        VehicleEntry inside = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);
        inside.chargeStay(new Charge(RateType.STANDARD, 3000L, 1, true, 3000L));
        inside.clearStayCharge();
        assertThat(inside.getCharge()).isNull();

        VehicleEntry left = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);
        left.chargeStay(new Charge(RateType.STANDARD, 3000L, 1, true, 3000L));
        left.close(ENTRY_TIME.plusSeconds(600), operator);
        left.clearStayCharge();
        assertThat(left.getCharge()).isNotNull();
    }

    @Test
    void aClosedEntryCannotBeCharged() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);
        entry.close(ENTRY_TIME.plusSeconds(60), operator);

        assertThatThrownBy(() -> entry.chargeStay(new Charge(RateType.STANDARD, 3000L, 1, true, 3000L)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void activeEntryHasNoCharge() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);

        assertThat(entry.getCharge()).isNull();
    }

    @Test
    void cannotBeClosedTwice() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);
        entry.close(ENTRY_TIME.plusSeconds(60), operator);

        assertThatThrownBy(() -> entry.close(ENTRY_TIME.plusSeconds(120), operator))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void exitCannotBeBeforeTheEntry() {
        VehicleEntry entry = VehicleEntry.register(PLATE, VehicleType.CAR, carSpace, ENTRY_TIME, operator);

        assertThatThrownBy(() -> entry.close(ENTRY_TIME.minusSeconds(1), operator))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void spaceMustMatchTheVehicleType() {
        assertThatThrownBy(() -> VehicleEntry.register(PLATE, VehicleType.MOTORCYCLE, carSpace, ENTRY_TIME, operator))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
