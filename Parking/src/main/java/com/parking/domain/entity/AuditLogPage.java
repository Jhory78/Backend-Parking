package com.parking.domain.entity;

import java.util.List;

/**
 * @param entries most recent first.
 * @param page    zero-based.
 */
public record AuditLogPage(List<AuditEntry> entries, int page, int size, long totalElements, int totalPages) {
}
