package com.parking.application.port.in;

import com.parking.domain.entity.AuditEvent;

/**
 * Writes an operation to the audit log. Called by the other use cases after each successful change,
 * inside their transaction: if the change is rolled back, so is its entry.
 */
@FunctionalInterface
public interface RecordAuditEventUseCase {

    /** Without an explicit actor in the event, the entry records the authenticated account. */
    void record(AuditEvent event);
}
