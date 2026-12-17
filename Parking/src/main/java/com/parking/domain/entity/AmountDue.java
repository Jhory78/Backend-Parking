package com.parking.domain.entity;

import java.time.Instant;

/**
 * What a vehicle has to pay before it can leave (RF-56).
 *
 * @param kind         the whole stay, or the time after the last payment.
 * @param chargedFrom  start of the charged time: the entry, or the last payment.
 * @param chargedUntil end of the charged time: now while the vehicle is inside, or its exit.
 * @param charge       how much and why.
 */
public record AmountDue(PaymentKind kind, Instant chargedFrom, Instant chargedUntil, Charge charge) {

    public long amount() {
        return charge.amount();
    }
}
