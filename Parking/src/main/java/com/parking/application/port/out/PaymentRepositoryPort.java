package com.parking.application.port.out;

import com.parking.domain.entity.Payment;

public interface PaymentRepositoryPort {

    /**
     * @throws com.parking.domain.exception.PaymentAlreadyRegisteredException when the entry was paid meanwhile.
     */
    Payment save(Payment payment);

    boolean existsByEntryId(Long entryId);
}
