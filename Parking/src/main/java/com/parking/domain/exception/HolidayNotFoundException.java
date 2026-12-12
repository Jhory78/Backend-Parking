package com.parking.domain.exception;

public class HolidayNotFoundException extends ResourceNotFoundException {

    public HolidayNotFoundException() {
        super("La fecha no está configurada como festivo");
    }
}
