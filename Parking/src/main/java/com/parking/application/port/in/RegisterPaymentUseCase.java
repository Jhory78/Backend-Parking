package com.parking.application.port.in;

import com.parking.domain.entity.Payment;

public interface RegisterPaymentUseCase {

    /**
     * RF-30, RF-56: registers the payment of what the entry owes now: its stay, calculated at the payment, or the
     * extra time after the grace time. Vehicles that left before RF-56 pay the charge calculated at their exit.
     *
     * @throws com.parking.domain.exception.EntryNotFoundException             when the entry does not exist.
     * @throws com.parking.domain.exception.ChargeNotAvailableException        when the entry has no charge.
     * @throws com.parking.domain.exception.PaymentAlreadyRegisteredException when it owes nothing now.
     */
    Payment registerPayment(RegisterPaymentCommand command);
}
