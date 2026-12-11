package com.parking.domain.exception;

/**
 * Only a vehicle that is still inside can have its entry cancelled.
 */
public class EntryNotActiveException extends BusinessRuleException {

    public EntryNotActiveException(String plate) {
        super("El ingreso de %s ya no está activo: el vehículo ya salió o el ingreso fue cancelado".formatted(plate));
    }
}
