package com.parking.infrastructure.adapter.in.rest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Why an entry is cancelled or a payment is voided (RF-32). Goes to the audit log (RF-33).
 */
public record ReasonRequest(

        @NotBlank(message = "El motivo es obligatorio")
        @Size(min = 5, max = 255, message = "El motivo debe tener entre 5 y 255 caracteres")
        String reason
) {
}
