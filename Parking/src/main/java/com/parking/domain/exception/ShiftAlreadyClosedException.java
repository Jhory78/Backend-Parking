package com.parking.domain.exception;

/** RF-53: the same shift was closed twice at the same time. */
public class ShiftAlreadyClosedException extends BusinessRuleException {

    public ShiftAlreadyClosedException() {
        super("Este turno ya fue cerrado");
    }
}
