package com.parking.domain.exception;

/**
 * Cancelled entries, and entries closed before rates existed, have no charge to pay.
 */
public class ChargeNotAvailableException extends BusinessRuleException {

    public ChargeNotAvailableException() {
        super("Este ingreso no tiene cobro: fue cancelado o se cerró antes de que existieran las tarifas");
    }
}
