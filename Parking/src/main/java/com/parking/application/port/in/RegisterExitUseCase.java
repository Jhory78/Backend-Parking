package com.parking.application.port.in;

import com.parking.domain.entity.VehicleEntry;

/**
 * Exit of a vehicle: closes its active entry, calculates its charge with the tariff in force (RF-25 to RF-28)
 * The vehicle keeps its space until the charge is paid with {@link RegisterPaymentUseCase} (RF-34).
 */
public interface RegisterExitUseCase {

    VehicleEntry registerExit(String plate, Long operatorId);
}
