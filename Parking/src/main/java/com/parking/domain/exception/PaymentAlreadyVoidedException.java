package com.parking.domain.exception;

/**
 * RF-32: a payment is voided once.
 */
public class PaymentAlreadyVoidedException extends BusinessRuleException {

    public PaymentAlreadyVoidedException(Long paymentId) {
        super("El pago %d ya fue anulado".formatted(paymentId));
    }
}
