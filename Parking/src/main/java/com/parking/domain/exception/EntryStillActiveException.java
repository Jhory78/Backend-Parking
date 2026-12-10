package com.parking.domain.exception;

/**
 * A charge is paid after the exit, which is when it is calculated.
 */
public class EntryStillActiveException extends BusinessRuleException {

    public EntryStillActiveException(String plate) {
        super("El vehículo %s aún no registra su salida; registra la salida antes del pago".formatted(plate));
    }
}
