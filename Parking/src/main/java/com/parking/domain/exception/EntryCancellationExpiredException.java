package com.parking.domain.exception;

/**
 * An operator can only cancel an entry right after registering it; later, only an administrator can.
 */
public class EntryCancellationExpiredException extends BusinessRuleException {

    public EntryCancellationExpiredException(long minutes) {
        super(("Solo se puede cancelar un ingreso en los primeros %d minutos; después debe hacerlo un administrador"
                + " o registrarse la salida").formatted(minutes));
    }
}
