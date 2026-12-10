package com.parking.infrastructure.adapter.in.rest.mapper;

import com.parking.domain.entity.AuditEntry;
import com.parking.domain.entity.AuditLogPage;
import com.parking.infrastructure.adapter.in.rest.dto.AuditEntryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.AuditLogResponse;
import org.springframework.stereotype.Component;

@Component
public class AuditRestMapper {

    public AuditLogResponse toResponse(AuditLogPage auditLog) {
        return new AuditLogResponse(
                auditLog.entries().stream().map(this::toResponse).toList(),
                auditLog.page(),
                auditLog.size(),
                auditLog.totalElements(),
                auditLog.totalPages());
    }

    private AuditEntryResponse toResponse(AuditEntry entry) {
        return new AuditEntryResponse(
                entry.getId(),
                entry.getOccurredAt(),
                entry.getActorId(),
                entry.getActorEmail(),
                entry.getAction(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getOldValue(),
                entry.getNewValue());
    }
}
