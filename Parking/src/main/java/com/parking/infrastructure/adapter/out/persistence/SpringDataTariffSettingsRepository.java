package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.TariffSettings;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpringDataTariffSettingsRepository extends JpaRepository<TariffSettings, Long> {
}
