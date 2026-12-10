package com.parking.application.port.out;

import com.parking.domain.entity.Tariff;

public interface TariffRepositoryPort {

    /** The tariff in force: every rate, the settings and the holidays. */
    Tariff load();
}
