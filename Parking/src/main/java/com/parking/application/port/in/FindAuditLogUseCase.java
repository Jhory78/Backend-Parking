package com.parking.application.port.in;

import com.parking.domain.entity.AuditLogPage;
import com.parking.domain.entity.AuditLogQuery;

public interface FindAuditLogUseCase {

    /**
     * Most recent first.
     *
     * @throws com.parking.domain.exception.FieldValidationException when the page or the dates are invalid.
     */
    AuditLogPage findAuditLog(AuditLogQuery query);
}
