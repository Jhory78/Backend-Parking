package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataPaymentRepository extends JpaRepository<Payment, Long> {

    boolean existsByEntryId(Long entryId);
}
