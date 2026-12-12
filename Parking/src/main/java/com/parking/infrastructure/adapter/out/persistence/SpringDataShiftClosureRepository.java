package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.ShiftClosure;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

interface SpringDataShiftClosureRepository extends JpaRepository<ShiftClosure, Long> {

    Optional<ShiftClosure> findFirstByOperatorIdOrderByClosedAtDescIdDesc(Long operatorId);

    Optional<ShiftClosure> findFirstByOperatorIdAndClosedAtLessThanOrderByClosedAtDescIdDesc(Long operatorId,
                                                                                          Instant closedAt);

    @EntityGraph(attributePaths = {"operator"})
    Page<ShiftClosure> findAllByOperatorId(Long operatorId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"operator"})
    Page<ShiftClosure> findAll(Pageable pageable);
}
