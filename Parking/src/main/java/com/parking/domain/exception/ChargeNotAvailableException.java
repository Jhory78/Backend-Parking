package com.parking.domain.exception;

/**
 * Entries closed before rates existed have no charge to pay.
 */
public class ChargeNotAvailableException extends BusinessRuleException {

    public ChargeNotAvailableException() {
        super("Este ingreso se cerró antes de que existieran las tarifas: no tiene cobro calculado");
    }
}
