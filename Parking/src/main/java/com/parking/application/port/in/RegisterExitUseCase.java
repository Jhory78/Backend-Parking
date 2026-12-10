package com.parking.application.port.in;

import com.parking.domain.entity.VehicleEntry;

/**
 * Exit of a vehicle: closes its active entry, calculates its charge with the tariff in force (RF-25 to RF-28)
 * and frees its space. The charge is paid afterwards with {@link RegisterPaymentUseCase}.
 */
public interface RegisterExitUseCase {

    VehicleEntry registerExit(String plate);
}
