package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.ShiftClosure;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * RF-53. Both fields are optional.
 *
 * @param cashCounted cash the operator counted, in whole pesos; compared with the expected cash.
 * @param notes       remarks for the administration.
 */
public record CloseShiftRequest(
        @PositiveOrZero(message = "El efectivo contado no puede ser negativo")
        @Max(value = ShiftClosure.CASH_COUNTED_MAX, message = "El efectivo contado no puede superar $1.000.000.000")
        Long cashCounted,

        @Size(max = ShiftClosure.NOTES_MAX_LENGTH, message = "Las observaciones no pueden superar 500 caracteres")
        String notes
) {
}
