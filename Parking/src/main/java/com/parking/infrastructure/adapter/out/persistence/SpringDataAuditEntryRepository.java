package com.parking.infrastructure.adapter.out.persistence;

import com.parking.domain.entity.AuditEntry;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;

/**
 * Only the operations the audit log needs: no update or delete methods are exposed.
 */
interface SpringDataAuditEntryRepository extends Repository<AuditEntry, Long>, JpaSpecificationExecutor<AuditEntry> {

    AuditEntry save(AuditEntry entry);
}
