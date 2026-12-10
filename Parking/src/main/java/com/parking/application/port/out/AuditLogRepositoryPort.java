package com.parking.application.port.out;

import com.parking.domain.entity.AuditEntry;
import com.parking.domain.entity.AuditLogPage;
import com.parking.domain.entity.AuditLogQuery;

/**
 * Append-only: entries can be added and read, never changed or deleted.
 */
public interface AuditLogRepositoryPort {

    AuditEntry save(AuditEntry entry);

    AuditLogPage find(AuditLogQuery query);
}
