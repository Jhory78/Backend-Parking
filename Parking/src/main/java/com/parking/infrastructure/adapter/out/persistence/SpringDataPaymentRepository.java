package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface SpringDataPaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByEntryIdAndVoidedAtIsNull(Long entryId);

    /** The operator comes in the same query: the history shows who registered each payment. */
    @Query("SELECT p FROM Payment p JOIN FETCH p.registeredBy WHERE p.entry.id IN :entryIds AND p.voidedAt IS NULL")
    List<Payment> findValidByEntryIdIn(@Param("entryIds") Collection<Long> entryIds);

    @Query("SELECT p FROM Payment p JOIN FETCH p.entry WHERE p.paidAt >= :from AND p.paidAt < :to ORDER BY p.paidAt, p.id")
    List<Payment> findPaidBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT p FROM Payment p WHERE p.registeredBy.id = :operatorId AND p.paidAt > :after AND p.paidAt <= :until")
    List<Payment> findRegisteredBy(@Param("operatorId") Long operatorId, @Param("after") Instant after,
                                   @Param("until") Instant until);
}
