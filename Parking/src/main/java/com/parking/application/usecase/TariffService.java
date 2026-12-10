package com.parking.application.usecase;

import com.parking.application.port.in.FindTariffUseCase;
import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffOverview;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * RF-27: the tariff in force. Configuring it is Sprint 5 (RF-35 to RF-39).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TariffService implements FindTariffUseCase {

    private final TariffRepositoryPort tariffRepository;
    private final Clock clock;

    @Override
    public TariffOverview findTariff() {
        Tariff tariff = tariffRepository.load();
        Instant now = clock.instant();
        return new TariffOverview(tariff, tariff.rateTypeAt(now),
                tariff.holidaysFrom(now.atZone(tariff.settings().zone()).toLocalDate()));
    }
}
