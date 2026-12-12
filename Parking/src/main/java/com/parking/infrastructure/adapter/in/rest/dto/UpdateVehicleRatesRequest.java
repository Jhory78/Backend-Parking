package com.parking.infrastructure.adapter.in.rest.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * RF-35, RF-36: the hourly rates of one vehicle type, in whole Colombian pesos, including its night (RF-37)
 * and holiday (RF-38) values.
 */
public record UpdateVehicleRatesRequest(

        @NotNull(message = "La tarifa normal es obligatoria")
        @PositiveOrZero(message = "La tarifa normal no puede ser negativa")
        @Max(value = MAX_AMOUNT, message = "La tarifa normal no puede superar $1.000.000")
        Long standard,

        @NotNull(message = "La tarifa nocturna es obligatoria")
        @PositiveOrZero(message = "La tarifa nocturna no puede ser negativa")
        @Max(value = MAX_AMOUNT, message = "La tarifa nocturna no puede superar $1.000.000")
        Long night,

        @NotNull(message = "La tarifa festiva es obligatoria")
        @PositiveOrZero(message = "La tarifa festiva no puede ser negativa")
        @Max(value = MAX_AMOUNT, message = "La tarifa festiva no puede superar $1.000.000")
        Long holiday
) {

    public static final long MAX_AMOUNT = 1_000_000;
}
