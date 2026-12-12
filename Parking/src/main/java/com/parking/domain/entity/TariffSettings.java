package com.parking.domain.entity;

import com.parking.domain.exception.FieldValidationException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.time.ZoneId;

/**
 * The part of the tariff that is not an hourly rate: night range (RF-37), minimum charge (RF-39) and the zone
 * that decides whether an exit is at night or on a holiday. A single row.
 */
@Entity
@Table(name = "tariff_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TariffSettings {

    public static final long SINGLE_ROW_ID = 1L;

    @Id
    private Long id;

    /** Local time; the range may cross midnight. */
    @Column(name = "night_start", nullable = false)
    private LocalTime nightStart;

    /** Local time, exclusive. */
    @Column(name = "night_end", nullable = false)
    private LocalTime nightEnd;

    @Column(name = "minimum_charge", nullable = false)
    private long minimumCharge;

    @Column(name = "time_zone", nullable = false, length = 40)
    private String timeZone;

    public static TariffSettings of(LocalTime nightStart, LocalTime nightEnd, long minimumCharge, ZoneId zone) {
        TariffSettings settings = new TariffSettings();
        settings.id = SINGLE_ROW_ID;
        settings.changeNightRange(nightStart, nightEnd);
        settings.changeMinimumCharge(minimumCharge);
        settings.timeZone = zone.getId();
        return settings;
    }

    /**
     * RF-37: the night range, in local time. It may cross midnight (19:00 to 06:00).
     *
     * @throws FieldValidationException when it starts and ends at the same time.
     */
    public void changeNightRange(LocalTime nightStart, LocalTime nightEnd) {
        if (nightStart.equals(nightEnd)) {
            throw new FieldValidationException("nightEnd", "El horario nocturno debe terminar a una hora distinta de la de inicio");
        }
        this.nightStart = nightStart;
        this.nightEnd = nightEnd;
    }

    /** RF-39: the least a stay is charged, whatever its duration. */
    public void changeMinimumCharge(long minimumCharge) {
        if (minimumCharge < 0) {
            throw new IllegalArgumentException("The minimum charge cannot be negative");
        }
        this.minimumCharge = minimumCharge;
    }

    public ZoneId zone() {
        return ZoneId.of(timeZone);
    }

    /** The range is {@code [nightStart, nightEnd)}, wrapping around midnight when it ends before it starts. */
    public boolean isNight(LocalTime time) {
        if (nightStart.equals(nightEnd)) {
            return false;
        }
        if (nightStart.isBefore(nightEnd)) {
            return !time.isBefore(nightStart) && time.isBefore(nightEnd);
        }
        return !time.isBefore(nightStart) || time.isBefore(nightEnd);
    }
}
