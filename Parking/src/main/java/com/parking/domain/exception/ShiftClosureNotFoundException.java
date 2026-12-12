package com.parking.domain.exception;

/** RF-53: also for the closing of another operator, which an operator cannot see. */
public class ShiftClosureNotFoundException extends ResourceNotFoundException {

    public ShiftClosureNotFoundException() {
        super("Cierre de turno no encontrado");
    }
}
