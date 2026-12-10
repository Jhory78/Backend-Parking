package com.parking.infrastructure.adapter.in.rest.dto;

import java.util.List;

/**
 * @param content most recent first.
 * @param page    zero-based.
 */
public record AuditLogResponse(
        List<AuditEntryResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
