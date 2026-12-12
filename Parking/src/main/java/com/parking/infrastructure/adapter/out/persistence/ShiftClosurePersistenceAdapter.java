package com.parking.infrastructure.adapter.out.persistence;

import com.parking.application.port.out.ShiftClosureRepositoryPort;
import com.parking.domain.entity.ShiftClosure;
import com.parking.domain.exception.ShiftAlreadyClosedException;
import com.parking.domain.shift.ShiftClosurePage;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ShiftClosurePersistenceAdapter implements ShiftClosureRepositoryPort {

    private static final Sort MOST_RECENT_FIRST = Sort.by(Sort.Direction.DESC, "closedAt", "id");

    private final SpringDataShiftClosureRepository springDataRepository;

    /** UNIQUE (operator_id, started_at) rejects a second closing of the same shift made at the same time. */
    @Override
    public ShiftClosure save(ShiftClosure closure) {
        try {
            return springDataRepository.saveAndFlush(closure);
        } catch (DataIntegrityViolationException ex) {
            throw new ShiftAlreadyClosedException();
        }
    }

    @Override
    public Optional<ShiftClosure> findById(Long closureId) {
        return springDataRepository.findById(closureId);
    }

    @Override
    public Optional<ShiftClosure> findLatestByOperator(Long operatorId) {
        return springDataRepository.findFirstByOperatorIdOrderByClosedAtDescIdDesc(operatorId);
    }

    @Override
    public Optional<ShiftClosure> findPrevious(ShiftClosure closing) {
        return springDataRepository.findFirstByOperatorIdAndClosedAtLessThanOrderByClosedAtDescIdDesc(
                closing.getOperator().getId(), closing.getClosedAt());
    }

    @Override
    public ShiftClosurePage findPage(Long operatorId, int page, int size) {
        PageRequest request = PageRequest.of(page, size, MOST_RECENT_FIRST);
        Page<ShiftClosure> result = operatorId == null
                ? springDataRepository.findAll(request)
                : springDataRepository.findAllByOperatorId(operatorId, request);
        return new ShiftClosurePage(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }
}
