package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditEntityType;

import java.time.Instant;

/**
 * @param actorId    null when nobody was authenticated (a failed login).
 * @param actorEmail in a failed login, the email that was tried.
 * @param oldValue   {@code "field=value; field=value"}; null when there was no previous state.
 * @param newValue   {@code "field=value; field=value"}.
 */
public record AuditEntryResponse(
        Long id,
        Instant occurredAt,
        Long actorId,
        String actorEmail,
        AuditAction action,
        AuditEntityType entityType,
        String entityId,
        String oldValue,
        String newValue
) {
}
