package com.parking.infrastructure.adapter.out.persistence;

import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.domain.entity.Payment;
import com.parking.domain.exception.PaymentAlreadyRegisteredException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PaymentPersistenceAdapter implements PaymentRepositoryPort {

    private final SpringDataPaymentRepository springDataRepository;

    /**
     * The use case already checks for a previous payment; the UNIQUE constraint on {@code entry_id}
     * catches two payments of the same entry registered at the same time.
     */
    @Override
    public Payment save(Payment payment) {
        try {
            return springDataRepository.saveAndFlush(payment);
        } catch (DataIntegrityViolationException ex) {
            throw new PaymentAlreadyRegisteredException();
        }
    }

    @Override
    public boolean existsByEntryId(Long entryId) {
        return springDataRepository.existsByEntryId(entryId);
    }
}
