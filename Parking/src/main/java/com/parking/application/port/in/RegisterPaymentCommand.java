package com.parking.application.port.in;

import com.parking.domain.entity.PaymentMethod;

/**
 * Payment of the charge of a closed entry. The amount is not part of it: it is the one calculated at the exit.
 *
 * @param operatorId account that registers the payment.
 */
public record RegisterPaymentCommand(Long entryId, PaymentMethod method, Long operatorId) {
}
