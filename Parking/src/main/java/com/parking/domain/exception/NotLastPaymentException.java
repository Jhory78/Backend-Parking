package com.parking.domain.exception;

/**
 * RF-32, RF-56: payments of an entry are voided from the last one, so the time they cover has no gaps.
 */
public class NotLastPaymentException extends BusinessRuleException {

    public NotLastPaymentException() {
        super("Solo se puede anular el último pago del ingreso; anula primero los pagos posteriores");
    }
}
