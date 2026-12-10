package com.parking.domain.entity;

/**
 * Whether the charge of an entry was paid (RF-30).
 */
public enum PaymentStatus {

    /** Nothing to pay: the vehicle is still inside, or it left before rates existed. */
    NO_CHARGE,

    /** The exit calculated a charge that has not been paid yet. */
    PENDING,

    /** The charge was paid. */
    PAID;

    /**
     * @param payment the payment of {@code entry}, or null when there is none.
     */
    public static PaymentStatus of(VehicleEntry entry, Payment payment) {
        if (payment != null) {
            return PAID;
        }
        return entry.getCharge() == null ? NO_CHARGE : PENDING;
    }
}
