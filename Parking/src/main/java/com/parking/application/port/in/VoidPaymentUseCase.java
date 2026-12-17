package com.parking.application.port.in;

import com.parking.domain.entity.Payment;

/**
 * RF-32, RF-33: an administrator voids a payment registered by mistake. The payment is kept, marked as voided
 * with the reason, the entry can be paid again, and the audit log records the change.
 */
public interface VoidPaymentUseCase {

    /**
     * @throws com.parking.domain.exception.PaymentNotFoundException      when the payment does not exist.
     * @throws com.parking.domain.exception.PaymentAlreadyVoidedException when it was already voided.
     * @throws com.parking.domain.exception.NotLastPaymentException       when the entry has a later valid payment.
     * @throws com.parking.domain.exception.FieldValidationException      when the reason is too short or too long.
     */
    Payment voidPayment(VoidPaymentCommand command);
}
