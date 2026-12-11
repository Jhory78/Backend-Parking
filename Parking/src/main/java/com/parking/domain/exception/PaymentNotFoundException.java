package com.parking.domain.exception;

public class PaymentNotFoundException extends ResourceNotFoundException {

    public PaymentNotFoundException() {
        super("El pago no existe");
    }
}
