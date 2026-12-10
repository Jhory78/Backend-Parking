package com.parking.domain.entity;

import java.util.List;

/**
 * The tariff in force as shown to operators (RF-27).
 *
 * @param applicableNow     rate that a vehicle leaving now would pay.
 * @param upcomingHolidays  from today on, in order.
 */
public record TariffOverview(Tariff tariff, RateType applicableNow, List<Holiday> upcomingHolidays) {
}
