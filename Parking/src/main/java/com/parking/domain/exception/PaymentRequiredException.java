package com.parking.domain.exception;

import com.parking.domain.entity.AmountDue;
import com.parking.domain.entity.PaymentKind;
import com.parking.domain.entity.StayBilling;

import java.util.Locale;

/**
 * RF-56: the vehicle pays before leaving. Thrown when it has not paid, or when it stayed more than the grace
 * time after paying.
 */
public class PaymentRequiredException extends BusinessRuleException {

    private static final Locale COLOMBIA = Locale.forLanguageTag("es-CO");

    private final transient AmountDue amountDue;

    public PaymentRequiredException(String plate, AmountDue amountDue) {
        super(message(plate, amountDue));
        this.amountDue = amountDue;
    }

    public AmountDue getAmountDue() {
        return amountDue;
    }

    private static String message(String plate, AmountDue amountDue) {
        String amount = String.format(COLOMBIA, "$ %,d", amountDue.amount());
        if (amountDue.kind() == PaymentKind.EXTRA) {
            return "El vehículo %s superó los %d minutos para salir después de pagar; debe pagar %s de tiempo adicional"
                    .formatted(plate, StayBilling.EXIT_GRACE.toMinutes(), amount);
        }
        return "El vehículo %s debe pagar %s antes de salir".formatted(plate, amount);
    }
}
