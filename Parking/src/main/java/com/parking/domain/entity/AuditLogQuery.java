package com.parking.domain.entity;

import java.time.Instant;

/**
 * Page of the audit log to read. Every filter is optional: null means any value.
 *
 * @param from earliest time, inclusive.
 * @param to   latest time, exclusive.
 * @param page zero-based.
 */
public record AuditLogQuery(AuditAction action, AuditEntityType entityType, String entityId, Long actorId,
                            Instant from, Instant to, int page, int size) {
}
