package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.PaymentMethod;
import jakarta.validation.constraints.NotNull;

/**
 * RF-30. There is no amount: it is the one calculated at the exit.
 *
 * @param entryId the {@code id} returned by {@code POST /entries/exit}.
 */
public record RegisterPaymentRequest(

        @NotNull(message = "El ingreso es obligatorio")
        Long entryId,

        @NotNull(message = "El método de pago es obligatorio")
        PaymentMethod method
) {
}
