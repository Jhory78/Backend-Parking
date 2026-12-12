package com.parking.domain.entity;

/** Where a vehicle is now, from its latest entry (RF-47). */
public enum VehicleState {

    /** It is parked: its entry is active. */
    INSIDE,

    /** Its exit was registered but the charge was not paid, so its space is still held (RF-34). */
    AWAITING_PAYMENT,

    /** It left: the charge was paid, or there was nothing to pay. */
    LEFT
}
