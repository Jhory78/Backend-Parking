package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

interface SpringDataHolidayRepository extends JpaRepository<Holiday, LocalDate> {
}
