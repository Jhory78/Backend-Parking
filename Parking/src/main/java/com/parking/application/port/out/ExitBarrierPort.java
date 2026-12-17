package com.parking.application.port.out;

/**
 * Physical barrier at the parking exit (RF-56): it opens only for a vehicle that paid and is within the grace time.
 */
public interface ExitBarrierPort {

    /** Lets the vehicle with {@code plate} out; the barrier closes again by itself behind it. */
    void open(String plate);
}
