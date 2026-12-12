package com.parking.application.port.out;

import com.parking.domain.entity.Holiday;
import com.parking.domain.entity.Rate;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffSettings;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TariffRepositoryPort {

    /** The tariff in force: every rate, the settings and the holidays. */
    Tariff load();

    void saveRates(List<Rate> rates);

    void saveSettings(TariffSettings settings);

    Optional<Holiday> findHoliday(LocalDate date);

    void saveHoliday(Holiday holiday);

    void deleteHoliday(Holiday holiday);
}
