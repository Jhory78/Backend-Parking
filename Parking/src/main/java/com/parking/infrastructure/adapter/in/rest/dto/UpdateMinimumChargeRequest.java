package com.parking.infrastructure.adapter.in.rest.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * RF-39: the least a stay is charged, in whole Colombian pesos.
 */
public record UpdateMinimumChargeRequest(

        @NotNull(message = "La tarifa mínima es obligatoria")
        @PositiveOrZero(message = "La tarifa mínima no puede ser negativa")
        @Max(value = UpdateVehicleRatesRequest.MAX_AMOUNT, message = "La tarifa mínima no puede superar $1.000.000")
        Long minimumCharge
) {
}
