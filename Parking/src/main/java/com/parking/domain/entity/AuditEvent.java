package com.parking.domain.entity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * An operation to record in the audit log, before it gets its actor and time.
 * <p>
 * Values are written as {@code "field=value; field=value"}. Never put passwords or their hashes in them.
 *
 * @param entityId null when the operation is not about one record.
 * @param oldValue state before the operation; null when there was none (a creation).
 * @param newValue state after the operation.
 * @param actor    null to record the authenticated account.
 */
public record AuditEvent(AuditAction action, AuditEntityType entityType, String entityId,
                         String oldValue, String newValue, AuditActor actor) {

    public static AuditEvent of(AuditAction action, AuditEntityType entityType, Object entityId) {
        return new AuditEvent(action, entityType, entityId == null ? null : entityId.toString(), null, null, null);
    }

    /** Fields and values in the given order: {@code values("name", "Ana", "email", "ana@parking.com")}. */
    public static Map<String, Object> values(Object... fieldsAndValues) {
        if (fieldsAndValues.length % 2 != 0) {
            throw new IllegalArgumentException("Expected field and value pairs");
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < fieldsAndValues.length; i += 2) {
            values.put((String) fieldsAndValues[i], fieldsAndValues[i + 1]);
        }
        return values;
    }

    public AuditEvent before(Map<String, ?> values) {
        return new AuditEvent(action, entityType, entityId, describe(values), newValue, actor);
    }

    public AuditEvent after(Map<String, ?> values) {
        return new AuditEvent(action, entityType, entityId, oldValue, describe(values), actor);
    }

    /** Records only the fields whose value changed. A field only in {@code after} appears only after. */
    public AuditEvent changes(Map<String, ?> before, Map<String, ?> after) {
        Map<String, Object> changedBefore = new LinkedHashMap<>();
        Map<String, Object> changedAfter = new LinkedHashMap<>();
        after.forEach((field, value) -> {
            if (!Objects.equals(before.get(field), value)) {
                if (before.containsKey(field)) {
                    changedBefore.put(field, before.get(field));
                }
                changedAfter.put(field, value);
            }
        });
        return before(changedBefore).after(changedAfter);
    }

    public AuditEvent by(AuditActor actor) {
        return new AuditEvent(action, entityType, entityId, oldValue, newValue, actor);
    }

    private static String describe(Map<String, ?> values) {
        if (values.isEmpty()) {
            return null;
        }
        StringJoiner description = new StringJoiner("; ");
        values.forEach((field, value) -> description.add(field + "=" + (value == null ? "" : value)));
        return description.toString();
    }
}
