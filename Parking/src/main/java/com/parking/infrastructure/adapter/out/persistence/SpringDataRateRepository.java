package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.Rate;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataRateRepository extends JpaRepository<Rate, Long> {
}
