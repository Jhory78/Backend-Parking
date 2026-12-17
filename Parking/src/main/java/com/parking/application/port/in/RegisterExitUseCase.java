package com.parking.application.port.in;

import com.parking.domain.entity.VehicleStatus;

/**
 * Exit of a vehicle (RF-25, RF-56): it pays first with {@link RegisterPaymentUseCase}, and then leaves within the
 * grace time. The exit closes its active entry, frees its space and opens the exit barrier.
 * Both methods return the status after the exit, with the payments of the entry.
 */
public interface RegisterExitUseCase {

    /**
     * The operator types the plate.
     *
     * @throws com.parking.domain.exception.ActiveEntryNotFoundException when the plate is not inside.
     * @throws com.parking.domain.exception.PaymentRequiredException     when it has to pay first; the barrier stays
     *                                                                   closed.
     */
    VehicleStatus registerExit(String plate, Long operatorId);

    /**
     * RF-23, RF-24: the camera of the exit reads the plate, with the same rules as the entry (RF-01, RF-02).
     *
     * @throws com.parking.domain.exception.PlateNotRecognizedException when the plate cannot be read.
     * @throws com.parking.domain.exception.PaymentRequiredException    when it has to pay first.
     */
    VehicleStatus registerExitByCamera(byte[] image, Long operatorId);
}
