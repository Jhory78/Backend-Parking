package com.parking.application.port.in;

import com.parking.domain.entity.EntryHistoryPage;
import com.parking.domain.entity.EntryHistoryQuery;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.entity.VehicleStatus;

import java.util.List;

public interface FindEntriesUseCase {

    /** RF-10: vehicles inside, most recent entry first. */
    List<VehicleEntry> findActiveEntries();

    /** RF-10, RF-46: every stored entry, closed ones included, most recent first; filtered by the query. */
    EntryHistoryPage findHistory(EntryHistoryQuery query);

    /**
     * RF-47: where the vehicle with this plate is now, from its latest entry that was not cancelled.
     *
     * @throws com.parking.domain.exception.VehicleNotRegisteredException when the plate has no such entry.
     */
    VehicleStatus findVehicleStatus(String plate);
}
