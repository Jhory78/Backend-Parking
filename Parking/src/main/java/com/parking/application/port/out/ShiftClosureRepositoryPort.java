package com.parking.application.port.out;

import com.parking.domain.entity.ShiftClosure;
import com.parking.domain.shift.ShiftClosurePage;

import java.util.Optional;

public interface ShiftClosureRepositoryPort {

    /**
     * @throws com.parking.domain.exception.ShiftAlreadyClosedException when the same shift was closed meanwhile.
     */
    ShiftClosure save(ShiftClosure closure);

    Optional<ShiftClosure> findById(Long closureId);

    /** The most recent closing of the operator. */
    Optional<ShiftClosure> findLatestByOperator(Long operatorId);

    /** The closing of the operator right before {@code closing}: where that shift started. */
    Optional<ShiftClosure> findPrevious(ShiftClosure closing);

    /**
     * Most recent first.
     *
     * @param operatorId null for every operator.
     */
    ShiftClosurePage findPage(Long operatorId, int page, int size);
}
