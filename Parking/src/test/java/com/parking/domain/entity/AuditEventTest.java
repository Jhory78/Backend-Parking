package com.parking.domain.entity;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditEventTest {

    private static final AuditEvent USER_UPDATED = AuditEvent.of(AuditAction.USER_UPDATED, AuditEntityType.USER, 7L);

    @Test
    void valuesKeepTheirOrder() {
        AuditEvent event = USER_UPDATED.after(AuditEvent.values("name", "Ana", "email", "ana@parking.com", "role", null));

        assertThat(event.entityId()).isEqualTo("7");
        assertThat(event.newValue()).isEqualTo("name=Ana; email=ana@parking.com; role=");
    }

    @Test
    void valuesNeedFieldAndValuePairs() {
        assertThatThrownBy(() -> AuditEvent.values("name")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void changesKeepOnlyWhatChanged() {
        Map<String, Object> after = AuditEvent.values("name", "Ana María", "email", "ana@parking.com");
        after.put("passwordChanged", true);

        AuditEvent event = USER_UPDATED.changes(AuditEvent.values("name", "Ana", "email", "ana@parking.com"), after);

        assertThat(event.oldValue()).isEqualTo("name=Ana");
        assertThat(event.newValue()).isEqualTo("name=Ana María; passwordChanged=true");
    }

    @Test
    void nothingChangedRecordsNoValues() {
        Map<String, Object> profile = AuditEvent.values("name", "Ana");

        AuditEvent event = USER_UPDATED.changes(profile, profile);

        assertThat(event.oldValue()).isNull();
        assertThat(event.newValue()).isNull();
    }

    @Test
    void entryTakesTheActorAndTruncatesWhatDoesNotFit() {
        String longEmail = "x".repeat(300) + "@parking.com";

        AuditEntry entry = AuditEntry.record(USER_UPDATED.after(Map.of("name", "y".repeat(2000))),
                new AuditActor(null, longEmail), Instant.parse("2026-12-09T12:00:00Z"));

        assertThat(entry.getActorId()).isNull();
        assertThat(entry.getActorEmail()).hasSize(AuditEntry.MAX_EMAIL_LENGTH);
        assertThat(entry.getNewValue()).hasSize(AuditEntry.MAX_VALUE_LENGTH);
        assertThat(entry.getOccurredAt()).isEqualTo(Instant.parse("2026-12-09T12:00:00Z"));
    }
}
