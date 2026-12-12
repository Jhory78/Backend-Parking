package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.VehicleEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;

import java.util.List;
import java.util.Optional;

interface SpringDataVehicleEntryRepository extends JpaRepository<VehicleEntry, Long>,
        JpaSpecificationExecutor<VehicleEntry> {

    Optional<VehicleEntry> findByPlateAndStatus(String plate, EntryStatus status);

    boolean existsByPlateAndStatus(String plate, EntryStatus status);

    @EntityGraph(attributePaths = {"space", "registeredBy"})
    Optional<VehicleEntry> findFirstByPlateAndStatusNotOrderByEntryTimeDescIdDesc(String plate, EntryStatus status);

    @EntityGraph(attributePaths = {"space", "registeredBy"})
    List<VehicleEntry> findAllByStatusOrderByEntryTimeDescIdDesc(EntryStatus status);

    @EntityGraph(attributePaths = {"space"})
    List<VehicleEntry> findAllByEntryTimeGreaterThanEqualAndEntryTimeLessThan(Instant from, Instant to);

    @EntityGraph(attributePaths = {"space"})
    List<VehicleEntry> findAllByRegisteredByIdAndEntryTimeGreaterThanAndEntryTimeLessThanEqual(
            Long operatorId, Instant after, Instant until);

    @EntityGraph(attributePaths = {"space"})
    List<VehicleEntry> findAllByExitRegisteredByIdAndExitTimeGreaterThanAndExitTimeLessThanEqual(
            Long operatorId, Instant after, Instant until);

    @Query("SELECT e FROM VehicleEntry e WHERE e.status <> :cancelled AND e.entryTime < :to"
            + " AND (e.exitTime IS NULL OR e.exitTime > :from)")
    List<VehicleEntry> findParkedBetween(@Param("from") Instant from, @Param("to") Instant to,
                                         @Param("cancelled") EntryStatus cancelled);

    @Override
    @EntityGraph(attributePaths = {"space", "registeredBy"})
    Page<VehicleEntry> findAll(Specification<VehicleEntry> specification, Pageable pageable);
}
