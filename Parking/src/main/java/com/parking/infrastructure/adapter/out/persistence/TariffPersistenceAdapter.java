package com.parking.infrastructure.adapter.out.persistence;

import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.domain.entity.Holiday;
import com.parking.domain.entity.Rate;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class TariffPersistenceAdapter implements TariffRepositoryPort {

    private final SpringDataRateRepository rateRepository;
    private final SpringDataTariffSettingsRepository settingsRepository;
    private final SpringDataHolidayRepository holidayRepository;

    /** The V7 migration creates the settings row: without it the tariff is misconfigured. */
    @Override
    public Tariff load() {
        TariffSettings settings = settingsRepository.findById(TariffSettings.SINGLE_ROW_ID)
                .orElseThrow(() -> new IllegalStateException("The tariff settings row is missing"));
        return new Tariff(rateRepository.findAll(), settings, holidayRepository.findAll());
    }

    @Override
    public void saveRates(List<Rate> rates) {
        rateRepository.saveAll(rates);
    }

    @Override
    public void saveSettings(TariffSettings settings) {
        settingsRepository.save(settings);
    }

    @Override
    public Optional<Holiday> findHoliday(LocalDate date) {
        return holidayRepository.findById(date);
    }

    @Override
    public void saveHoliday(Holiday holiday) {
        holidayRepository.save(holiday);
    }

    @Override
    public void deleteHoliday(Holiday holiday) {
        holidayRepository.delete(holiday);
    }
}
