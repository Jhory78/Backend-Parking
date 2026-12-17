package com.parking.domain.entity;

/**
 * Whether the charge of an entry was paid (RF-30).
 */
public enum PaymentStatus {

    /** Nothing paid or owed yet: the vehicle is still inside and has not paid (RF-56), or it left before rates existed. */
    NO_CHARGE,

    /** The vehicle left with its charge unpaid: it left before RF-56, or its payment was voided after the exit. */
    PENDING,

    /** The charge was paid. Inside the parking lot it may still owe extra time (RF-56). */
    PAID;

    /**
     * @param payment the last valid payment of {@code entry}, or null when there is none.
     */
    public static PaymentStatus of(VehicleEntry entry, Payment payment) {
        if (payment != null) {
            return PAID;
        }
        return entry.getCharge() == null ? NO_CHARGE : PENDING;
    }
}
