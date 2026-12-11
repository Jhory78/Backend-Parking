package com.parking.application.port.in;

/**
 * @param reason  why the payment is voided (RF-32).
 * @param adminId account that voids it.
 */
public record VoidPaymentCommand(Long paymentId, String reason, Long adminId) {
}
