package com.parking.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One row of the audit log: who did what, on which record and when.
 * <p>
 * Entries are only created: there is no method to change them, every column is
 * {@code updatable = false} and the repository port cannot delete them.
 */
@Entity
@Table(name = "audit_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEntry {

    static final int MAX_EMAIL_LENGTH = 255;
    static final int MAX_ENTITY_ID_LENGTH = 100;
    static final int MAX_VALUE_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "actor_id", updatable = false)
    private Long actorId;

    @Column(name = "actor_email", updatable = false, length = MAX_EMAIL_LENGTH)
    private String actorEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 40)
    private AuditAction action;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", updatable = false, length = 30)
    private AuditEntityType entityType;

    @Column(name = "entity_id", updatable = false, length = MAX_ENTITY_ID_LENGTH)
    private String entityId;

    @Column(name = "old_value", updatable = false, length = MAX_VALUE_LENGTH)
    private String oldValue;

    @Column(name = "new_value", updatable = false, length = MAX_VALUE_LENGTH)
    private String newValue;

    /**
     * @param actor null when nobody is authenticated.
     */
    public static AuditEntry record(AuditEvent event, AuditActor actor, Instant occurredAt) {
        AuditEntry entry = new AuditEntry();
        entry.occurredAt = occurredAt;
        entry.actorId = actor == null ? null : actor.id();
        entry.actorEmail = actor == null ? null : truncate(actor.email(), MAX_EMAIL_LENGTH);
        entry.action = event.action();
        entry.entityType = event.entityType();
        entry.entityId = truncate(event.entityId(), MAX_ENTITY_ID_LENGTH);
        entry.oldValue = truncate(event.oldValue(), MAX_VALUE_LENGTH);
        entry.newValue = truncate(event.newValue(), MAX_VALUE_LENGTH);
        return entry;
    }

    /** A failed login can carry any text as email: the log keeps what fits instead of losing the entry. */
    private static String truncate(String value, int maxLength) {
        return value == null || value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
