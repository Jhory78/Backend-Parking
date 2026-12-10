package com.parking.domain.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static com.parking.domain.entity.Tariffs.BOGOTA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RF-27, RF-28: which rate applies and how much a stay costs.
 */
class TariffTest {

    private final Tariff tariff = Tariffs.initial();

    private static Instant bogota(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(BOGOTA).toInstant();
    }

    // ── Hour or fraction ────────────────────────────────────────────

    @ParameterizedTest(name = "{0} seconds are {1} hours")
    @CsvSource({"0, 0", "1, 1", "3600, 1", "3601, 2", "3900, 2", "7200, 2", "86400, 24"})
    void everyStartedHourCountsAsAWholeOne(long seconds, int hours) {
        Instant entry = bogota("2026-10-14T08:00:00");

        assertThat(Tariff.billedHours(entry, entry.plusSeconds(seconds))).isEqualTo(hours);
    }

    @Test
    void chargeIsTheRateTimesTheHours() {
        Charge charge = tariff.charge(VehicleType.CAR, bogota("2026-10-14T08:00:00"), bogota("2026-10-14T10:05:00"));

        assertThat(charge).isEqualTo(new Charge(RateType.STANDARD, 3000L, 3, false, 9000L));
    }

    // ── Minimum charge (RF-39) ──────────────────────────────────────

    @Test
    void shortStaysPayTheMinimum() {
        Charge charge = tariff.charge(VehicleType.MOTORCYCLE,
                bogota("2026-10-14T08:00:00"), bogota("2026-10-14T08:20:00"));

        // 1 hour × 1 200 is below the minimum of 1 500
        assertThat(charge).isEqualTo(new Charge(RateType.STANDARD, 1200L, 1, true, 1500L));
    }

    @Test
    void leavingInTheSameSecondPaysTheMinimum() {
        Instant time = bogota("2026-10-14T08:00:00");

        assertThat(tariff.charge(VehicleType.CAR, time, time).amount()).isEqualTo(1500L);
    }

    // ── Rate chosen by the exit time (RF-27) ────────────────────────

    @ParameterizedTest(name = "leaving at {0} pays {1}")
    @CsvSource({
            "2026-10-14T06:00:00, STANDARD",
            "2026-10-14T18:59:59, STANDARD",
            "2026-10-14T19:00:00, NIGHT",
            "2026-10-14T23:30:00, NIGHT",
            "2026-10-15T00:00:00, NIGHT",
            "2026-10-15T05:59:59, NIGHT",
            "2026-12-25T12:00:00, HOLIDAY",
            "2026-12-25T21:00:00, HOLIDAY"
    })
    void rateDependsOnTheLocalExitTime(String localExit, RateType expected) {
        assertThat(tariff.rateTypeAt(bogota(localExit))).isEqualTo(expected);
    }

    @Test
    void theWholeStayIsChargedWithTheRateOfTheExit() {
        // In by day, out at night: 3 hours at the night rate
        Charge charge = tariff.charge(VehicleType.CAR, bogota("2026-10-14T17:00:00"), bogota("2026-10-14T19:30:00"));

        assertThat(charge).isEqualTo(new Charge(RateType.NIGHT, 3500L, 3, false, 10500L));
    }

    @Test
    void localTimeIsTheOneOfTheTariffZone() {
        // 23:00 UTC is 18:00 in Bogotá: still standard
        assertThat(tariff.rateTypeAt(Instant.parse("2026-10-14T23:00:00Z"))).isEqualTo(RateType.STANDARD);
        // 01:00 UTC on Christmas is still December 24 in Bogotá, at night
        assertThat(tariff.rateTypeAt(Instant.parse("2026-12-25T01:00:00Z"))).isEqualTo(RateType.NIGHT);
    }

    @Test
    void nightRangeMayNotCrossMidnight() {
        TariffSettings settings = TariffSettings.of(LocalTime.of(0, 0), LocalTime.of(5, 0), 0, BOGOTA);

        assertThat(settings.isNight(LocalTime.of(4, 59))).isTrue();
        assertThat(settings.isNight(LocalTime.of(5, 0))).isFalse();
        assertThat(settings.isNight(LocalTime.of(23, 0))).isFalse();
    }

    // ── Misconfiguration ────────────────────────────────────────────

    @Test
    void aMissingRateIsAConfigurationError() {
        Tariff withoutMotorcycles = new Tariff(List.of(Rate.of(VehicleType.CAR, RateType.STANDARD, 3000)),
                tariff.settings(), List.of());

        assertThatThrownBy(() -> withoutMotorcycles.hourlyRate(VehicleType.MOTORCYCLE, RateType.STANDARD))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ratesCannotBeNegative() {
        assertThatThrownBy(() -> Rate.of(VehicleType.CAR, RateType.STANDARD, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void upcomingHolidaysStartToday() {
        assertThat(tariff.holidaysFrom(LocalDate.of(2026, 12, 25))).extracting(Holiday::getName).containsExactly("Navidad");
        assertThat(tariff.holidaysFrom(LocalDate.of(2026, 12, 26))).isEmpty();
    }
}
