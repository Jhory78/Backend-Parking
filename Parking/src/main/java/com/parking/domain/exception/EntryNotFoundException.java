package com.parking.domain.exception;

public class EntryNotFoundException extends ResourceNotFoundException {

    public EntryNotFoundException() {
        super("El ingreso no existe");
    }
}
