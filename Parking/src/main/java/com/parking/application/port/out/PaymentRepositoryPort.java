package com.parking.application.port.out;

import com.parking.domain.entity.Payment;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRepositoryPort {

    /**
     * @throws com.parking.domain.exception.PaymentAlreadyRegisteredException when the entry was paid meanwhile.
     */
    Payment save(Payment payment);

    Optional<Payment> findById(Long paymentId);

    /** Whether the entry has a payment that was not voided. */
    boolean existsValidByEntryId(Long entryId);

    /** Valid (not voided) payments of the given entries, in one query; unpaid entries have none. */
    List<Payment> findValidByEntryIds(Collection<Long> entryIds);

    /** RF-48: payments with {@code from <= paidAt < to}, voided ones included, oldest first; with their entry. */
    List<Payment> findPaidBetween(Instant from, Instant to);

    /** RF-53: payments the operator registered with {@code after < paidAt <= until}, voided ones included. */
    List<Payment> findRegisteredBy(Long operatorId, Instant after, Instant until);
}
