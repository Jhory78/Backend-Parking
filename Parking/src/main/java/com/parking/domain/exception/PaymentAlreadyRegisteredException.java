package com.parking.domain.exception;

/**
 * RF-30: a stay is paid once.
 */
public class PaymentAlreadyRegisteredException extends BusinessRuleException {

    public PaymentAlreadyRegisteredException() {
        super("El cobro de este ingreso ya fue pagado");
    }
}
