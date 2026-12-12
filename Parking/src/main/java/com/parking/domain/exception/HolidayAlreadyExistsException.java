package com.parking.domain.exception;

import java.time.LocalDate;

/**
 * RF-38: a date is a holiday once.
 */
public class HolidayAlreadyExistsException extends BusinessRuleException {

    public HolidayAlreadyExistsException(LocalDate date) {
        super("El %s ya está configurado como festivo".formatted(date));
    }
}
