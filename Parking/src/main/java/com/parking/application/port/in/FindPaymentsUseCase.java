package com.parking.application.port.in;

import com.parking.domain.entity.Payment;

public interface FindPaymentsUseCase {

    /**
     * A payment, voided or not, with its entry: enough for its receipt (RF-31).
     *
     * @throws com.parking.domain.exception.PaymentNotFoundException when it does not exist.
     */
    Payment findPayment(Long paymentId);
}
