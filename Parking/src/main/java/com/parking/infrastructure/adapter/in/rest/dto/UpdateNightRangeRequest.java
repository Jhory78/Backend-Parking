package com.parking.infrastructure.adapter.in.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * RF-37: the night range in local time, {@code "HH:mm"}. {@code nightEnd} is exclusive and may be earlier than
 * {@code nightStart} when the range crosses midnight (19:00 to 06:00).
 */
public record UpdateNightRangeRequest(

        @NotBlank(message = "La hora de inicio es obligatoria")
        @Pattern(regexp = HH_MM, message = "Usa el formato HH:mm, por ejemplo 19:00")
        String nightStart,

        @NotBlank(message = "La hora de fin es obligatoria")
        @Pattern(regexp = HH_MM, message = "Usa el formato HH:mm, por ejemplo 06:00")
        String nightEnd
) {

    public static final String HH_MM = "^([01]\\d|2[0-3]):[0-5]\\d$";
}
