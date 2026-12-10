package com.parking.application.port.in;

import com.parking.domain.entity.Payment;

public interface RegisterPaymentUseCase {

    /**
     * RF-30: registers the payment of the charge calculated at the exit.
     *
     * @throws com.parking.domain.exception.EntryNotFoundException             when the entry does not exist.
     * @throws com.parking.domain.exception.EntryStillActiveException          when the vehicle has not left.
     * @throws com.parking.domain.exception.ChargeNotAvailableException        when the entry has no charge.
     * @throws com.parking.domain.exception.PaymentAlreadyRegisteredException when it was already paid.
     */
    Payment registerPayment(RegisterPaymentCommand command);
}
