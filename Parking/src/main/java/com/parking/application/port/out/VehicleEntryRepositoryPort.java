package com.parking.application.port.out;

import com.parking.domain.entity.EntryHistoryPage;
import com.parking.domain.entity.EntryHistoryQuery;
import com.parking.domain.entity.VehicleEntry;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface VehicleEntryRepositoryPort {

    /**
     * @throws com.parking.domain.exception.VehicleAlreadyInsideException when another active
     *         entry with the same plate was stored at the same time.
     */
    VehicleEntry save(VehicleEntry entry);

    Optional<VehicleEntry> findById(Long id);

    Optional<VehicleEntry> findActiveByPlate(String plate);

    boolean existsActiveByPlate(String plate);

    /** Most recent entry first. */
    List<VehicleEntry> findAllActive();

    /** Most recent entry first. */
    EntryHistoryPage findHistory(EntryHistoryQuery query);

    /** The most recent entry of the plate that was not cancelled, active or not. */
    Optional<VehicleEntry> findLatestNotCancelledByPlate(String plate);

    /** RF-49: entries with {@code from <= entryTime < to}, cancelled ones included, with their space. */
    List<VehicleEntry> findEnteredBetween(Instant from, Instant to);

    /** RF-50: entries that were not cancelled and whose vehicle was parked at some time between from and to. */
    List<VehicleEntry> findParkedBetween(Instant from, Instant to);

    /** RF-53: entries the operator registered with {@code after < entryTime <= until}, cancelled ones included. */
    List<VehicleEntry> findRegisteredBy(Long operatorId, Instant after, Instant until);

    /** RF-53: exits the operator registered with {@code after < exitTime <= until}. */
    List<VehicleEntry> findExitsRegisteredBy(Long operatorId, Instant after, Instant until);
}
