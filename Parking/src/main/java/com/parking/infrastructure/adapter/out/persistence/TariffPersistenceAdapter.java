package com.parking.infrastructure.adapter.out.persistence;

import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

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
}
