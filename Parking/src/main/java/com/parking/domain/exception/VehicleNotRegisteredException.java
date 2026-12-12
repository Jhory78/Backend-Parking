package com.parking.domain.exception;

/** The plate never entered the parking lot, or all its entries were cancelled (RF-47). */
public class VehicleNotRegisteredException extends ResourceNotFoundException {

    public VehicleNotRegisteredException(String plate) {
        super("No hay registros de la placa %s".formatted(plate));
    }
}
