package com.parking.domain.entity;

/** Where a vehicle is now, from its latest entry (RF-47). */
public enum VehicleState {

    /** It is parked and has to pay before leaving: its stay, or extra time after the grace time (RF-56). */
    INSIDE,

    /** It is parked and paid: it can leave until the end of the grace time (RF-56). */
    READY_TO_LEAVE,

    /** It left without paying, before RF-56, or its payment was voided after the exit. */
    AWAITING_PAYMENT,

    /** It left: the charge was paid, or there was nothing to pay. */
    LEFT
}
