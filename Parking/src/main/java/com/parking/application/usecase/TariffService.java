package com.parking.application.usecase;

import com.parking.application.port.in.ConfigureTariffUseCase;
import com.parking.application.port.in.FindTariffUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.Holiday;
import com.parking.domain.entity.Rate;
import com.parking.domain.entity.RateType;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffOverview;
import com.parking.domain.entity.TariffSettings;
import com.parking.domain.entity.VehicleType;
import com.parking.domain.exception.HolidayAlreadyExistsException;
import com.parking.domain.exception.HolidayNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * RF-27: the tariff in force. RF-35 to RF-39: the administrator configures it. Every change is audited with
 * the values before and after it; the charges already calculated are stored with the exit and do not change.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TariffService implements FindTariffUseCase, ConfigureTariffUseCase {

    private static final String NIGHT_START = "nightStart";
    private static final String NIGHT_END = "nightEnd";
    private static final String MINIMUM_CHARGE = "minimumCharge";

    private final TariffRepositoryPort tariffRepository;
    private final RecordAuditEventUseCase auditLog;
    private final Clock clock;

    @Override
    public TariffOverview findTariff() {
        Tariff tariff = tariffRepository.load();
        Instant now = clock.instant();
        return new TariffOverview(tariff, tariff.rateTypeAt(now),
                tariff.holidaysFrom(now.atZone(tariff.settings().zone()).toLocalDate()));
    }

    @Override
    @Transactional
    public TariffOverview updateVehicleRates(VehicleType vehicleType, long standard, long night, long holiday) {
        Map<RateType, Long> newValues = new EnumMap<>(Map.of(
                RateType.STANDARD, standard, RateType.NIGHT, night, RateType.HOLIDAY, holiday));
        List<Rate> rates = tariffRepository.load().rates().stream()
                .filter(rate -> rate.getVehicleType() == vehicleType)
                .toList();
        Map<String, Object> before = describe(rates);

        rates.forEach(rate -> rate.changeHourlyRate(newValues.get(rate.getRateType())));
        tariffRepository.saveRates(rates);

        auditLog.record(AuditEvent.of(AuditAction.RATES_UPDATED, AuditEntityType.TARIFF, vehicleType)
                .changes(before, describe(rates)));
        return findTariff();
    }

    @Override
    @Transactional
    public TariffOverview updateNightRange(LocalTime nightStart, LocalTime nightEnd) {
        TariffSettings settings = tariffRepository.load().settings();
        Map<String, Object> before = AuditEvent.values(NIGHT_START, settings.getNightStart(),
                NIGHT_END, settings.getNightEnd());

        settings.changeNightRange(nightStart, nightEnd);
        tariffRepository.saveSettings(settings);

        auditLog.record(AuditEvent.of(AuditAction.NIGHT_RANGE_UPDATED, AuditEntityType.TARIFF, "NIGHT_RANGE")
                .changes(before, AuditEvent.values(NIGHT_START, nightStart, NIGHT_END, nightEnd)));
        return findTariff();
    }

    @Override
    @Transactional
    public TariffOverview updateMinimumCharge(long minimumCharge) {
        TariffSettings settings = tariffRepository.load().settings();
        long oldMinimum = settings.getMinimumCharge();

        settings.changeMinimumCharge(minimumCharge);
        tariffRepository.saveSettings(settings);

        auditLog.record(AuditEvent.of(AuditAction.MINIMUM_CHARGE_UPDATED, AuditEntityType.TARIFF, "MINIMUM_CHARGE")
                .changes(AuditEvent.values(MINIMUM_CHARGE, oldMinimum), AuditEvent.values(MINIMUM_CHARGE, minimumCharge)));
        return findTariff();
    }

    @Override
    @Transactional
    public TariffOverview addHoliday(LocalDate date, String name) {
        if (tariffRepository.findHoliday(date).isPresent()) {
            throw new HolidayAlreadyExistsException(date);
        }
        Holiday holiday = Holiday.of(date, name);
        tariffRepository.saveHoliday(holiday);

        auditLog.record(AuditEvent.of(AuditAction.HOLIDAY_ADDED, AuditEntityType.HOLIDAY, date)
                .after(AuditEvent.values("date", date, "name", holiday.getName())));
        return findTariff();
    }

    @Override
    @Transactional
    public TariffOverview removeHoliday(LocalDate date) {
        Holiday holiday = tariffRepository.findHoliday(date).orElseThrow(HolidayNotFoundException::new);
        tariffRepository.deleteHoliday(holiday);

        auditLog.record(AuditEvent.of(AuditAction.HOLIDAY_REMOVED, AuditEntityType.HOLIDAY, date)
                .before(AuditEvent.values("date", date, "name", holiday.getName())));
        return findTariff();
    }

    /** {@code standard=3000; night=3500; holiday=4000}, always in that order. */
    private static Map<String, Object> describe(List<Rate> rates) {
        Map<String, Object> values = AuditEvent.values();
        for (RateType rateType : RateType.values()) {
            rates.stream()
                    .filter(rate -> rate.getRateType() == rateType)
                    .findFirst()
                    .ifPresent(rate -> values.put(rateType.name().toLowerCase(), rate.getHourlyRate()));
        }
        return values;
    }
}
