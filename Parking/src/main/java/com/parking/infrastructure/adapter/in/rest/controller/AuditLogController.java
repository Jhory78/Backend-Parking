package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.FindAuditLogUseCase;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditLogQuery;
import com.parking.infrastructure.adapter.in.rest.dto.AuditLogResponse;
import com.parking.infrastructure.adapter.in.rest.mapper.AuditRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Audit log: who did what and when. Read-only, and only for administrators.
 */
@RestController
@RequestMapping(ApiRoutes.AUDIT_LOG)
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AuditLogController {

    private final FindAuditLogUseCase findAuditLogUseCase;
    private final AuditRestMapper mapper;

    /** Most recent first. Every filter is optional; {@code to} is exclusive. */
    @GetMapping
    public AuditLogResponse findAuditLog(@RequestParam(required = false) AuditAction action,
                                         @RequestParam(required = false) AuditEntityType entityType,
                                         @RequestParam(required = false) String entityId,
                                         @RequestParam(required = false) Long actorId,
                                         @RequestParam(required = false) Instant from,
                                         @RequestParam(required = false) Instant to,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return mapper.toResponse(findAuditLogUseCase.findAuditLog(
                new AuditLogQuery(action, entityType, entityId, actorId, from, to, page, size)));
    }
}
