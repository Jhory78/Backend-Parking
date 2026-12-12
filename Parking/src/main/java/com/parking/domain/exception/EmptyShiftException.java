package com.parking.domain.exception;

/** RF-53: a shift without entries, exits or payments has nothing to close. */
public class EmptyShiftException extends BusinessRuleException {

    public EmptyShiftException() {
        super("No hay movimientos en el turno para cerrar");
    }
}
