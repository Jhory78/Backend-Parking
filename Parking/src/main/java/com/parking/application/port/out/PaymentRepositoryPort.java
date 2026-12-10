package com.parking.application.port.out;

import com.parking.domain.entity.Payment;

import java.util.Collection;
import java.util.List;

public interface PaymentRepositoryPort {

    /**
     * @throws com.parking.domain.exception.PaymentAlreadyRegisteredException when the entry was paid meanwhile.
     */
    Payment save(Payment payment);

    boolean existsByEntryId(Long entryId);

    /** Payments of the given entries, in one query; unpaid entries have none. */
    List<Payment> findByEntryIds(Collection<Long> entryIds);
}
