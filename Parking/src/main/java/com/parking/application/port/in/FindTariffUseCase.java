package com.parking.application.port.in;

import com.parking.domain.entity.TariffOverview;

public interface FindTariffUseCase {

    /** RF-27: rates, night range, minimum charge, upcoming holidays and the rate that applies right now. */
    TariffOverview findTariff();
}
