package com.parking.application.usecase;

import com.parking.application.port.in.FindAuditLogUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.out.AuditLogRepositoryPort;
import com.parking.application.port.out.CurrentActorPort;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEntry;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.AuditLogPage;
import com.parking.domain.entity.AuditLogQuery;
import com.parking.domain.exception.FieldValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

/**
 * Audit log: records the operations of the other use cases and lets administrators read them.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditService implements RecordAuditEventUseCase, FindAuditLogUseCase {

    static final int MAX_PAGE_SIZE = 100;

    private final AuditLogRepositoryPort auditLogRepository;
    private final CurrentActorPort currentActor;
    private final Clock clock;

    /** Joins the transaction of the caller, or opens one when there is none (a failed login). */
    @Override
    @Transactional
    public void record(AuditEvent event) {
        AuditActor actor = event.actor() != null ? event.actor() : currentActor.currentActor().orElse(null);
        auditLogRepository.save(AuditEntry.record(event, actor, clock.instant().truncatedTo(ChronoUnit.MILLIS)));
    }

    @Override
    public AuditLogPage findAuditLog(AuditLogQuery query) {
        if (query.page() < 0) {
            throw new FieldValidationException("page", "La página no puede ser negativa");
        }
        if (query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw new FieldValidationException("size",
                    "El tamaño de página debe estar entre 1 y %d".formatted(MAX_PAGE_SIZE));
        }
        if (query.from() != null && query.to() != null && query.from().isAfter(query.to())) {
            throw new FieldValidationException("from", "La fecha inicial no puede ser posterior a la final");
        }
        return auditLogRepository.find(query);
    }
}
