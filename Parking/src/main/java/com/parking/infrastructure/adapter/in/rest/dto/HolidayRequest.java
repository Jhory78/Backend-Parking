package com.parking.infrastructure.adapter.in.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * RF-38: a date with the holiday rate.
 *
 * @param date {@code "YYYY-MM-DD"}.
 */
public record HolidayRequest(

        @NotNull(message = "La fecha es obligatoria")
        LocalDate date,

        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
        String name
) {
}
