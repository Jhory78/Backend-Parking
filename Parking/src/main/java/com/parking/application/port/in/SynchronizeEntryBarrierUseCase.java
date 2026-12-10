package com.parking.application.port.in;

/**
 * Leaves the entry barrier consistent with the stored occupancy: blocked at full capacity,
 * open otherwise. Used when the application starts, before any space changes.
 */
public interface SynchronizeEntryBarrierUseCase {

    void synchronizeEntryBarrier();
}
