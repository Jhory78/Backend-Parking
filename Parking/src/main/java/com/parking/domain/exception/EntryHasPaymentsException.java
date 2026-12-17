package com.parking.domain.exception;

/**
 * RF-56: a vehicle that already paid is not cancelled; its payments are voided first (RF-32).
 */
public class EntryHasPaymentsException extends BusinessRuleException {

    public EntryHasPaymentsException() {
        super("El ingreso tiene pagos registrados; anúlalos antes de cancelarlo");
    }
}
