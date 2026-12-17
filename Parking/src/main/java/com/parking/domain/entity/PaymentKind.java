package com.parking.domain.entity;

/**
 * What a payment covers (RF-56).
 */
public enum PaymentKind {

    /** The stay from the entry until the payment, with the minimum charge (RF-28, RF-39). */
    STAY,

    /**
     * Time after a payment when the vehicle did not leave within {@link StayBilling#EXIT_GRACE}: every started
     * hour since that payment, without the minimum charge.
     */
    EXTRA
}
