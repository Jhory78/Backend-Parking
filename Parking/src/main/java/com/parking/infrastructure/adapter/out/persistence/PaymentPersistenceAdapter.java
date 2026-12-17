package com.parking.infrastructure.adapter.out.persistence;

import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.domain.entity.Payment;
import com.parking.domain.exception.PaymentAlreadyRegisteredException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class PaymentPersistenceAdapter implements PaymentRepositoryPort {

    private final SpringDataPaymentRepository springDataRepository;

    /**
     * The use case already checks what the entry owes; the UNIQUE constraint on ({@code active_entry_id},
     * {@code charged_from}) catches two payments of the same time registered at the same moment (RF-56).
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
    public Optional<Payment> findById(Long paymentId) {
        return springDataRepository.findById(paymentId);
    }

    @Override
    public boolean existsValidByEntryId(Long entryId) {
        return springDataRepository.existsByEntryIdAndVoidedAtIsNull(entryId);
    }

    @Override
    public List<Payment> findPaidBetween(Instant from, Instant to) {
        return springDataRepository.findPaidBetween(from, to);
    }

    @Override
    public List<Payment> findRegisteredBy(Long operatorId, Instant after, Instant until) {
        return springDataRepository.findRegisteredBy(operatorId, after, until);
    }

    @Override
    public List<Payment> findValidByEntryIds(Collection<Long> entryIds) {
        return entryIds.isEmpty() ? List.of() : springDataRepository.findValidByEntryIdIn(entryIds);
    }
}
