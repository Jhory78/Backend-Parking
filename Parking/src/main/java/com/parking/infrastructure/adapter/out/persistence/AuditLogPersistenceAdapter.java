package com.parking.infrastructure.adapter.out.persistence;

import com.parking.application.port.out.AuditLogRepositoryPort;
import com.parking.domain.entity.AuditEntry;
import com.parking.domain.entity.AuditLogPage;
import com.parking.domain.entity.AuditLogQuery;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class AuditLogPersistenceAdapter implements AuditLogRepositoryPort {

    private static final Sort MOST_RECENT_FIRST = Sort.by(Sort.Direction.DESC, "occurredAt", "id");

    private final SpringDataAuditEntryRepository springDataRepository;

    @Override
    public AuditEntry save(AuditEntry entry) {
        return springDataRepository.save(entry);
    }

    @Override
    public AuditLogPage find(AuditLogQuery query) {
        Page<AuditEntry> page = springDataRepository.findAll(
                matching(query), PageRequest.of(query.page(), query.size(), MOST_RECENT_FIRST));
        return new AuditLogPage(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    /** Built per query because PostgreSQL cannot type a NULL parameter in "(:from IS NULL OR ...)". */
    private static Specification<AuditEntry> matching(AuditLogQuery query) {
        return (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query.action() != null) {
                predicates.add(builder.equal(root.get("action"), query.action()));
            }
            if (query.entityType() != null) {
                predicates.add(builder.equal(root.get("entityType"), query.entityType()));
            }
            if (query.entityId() != null) {
                predicates.add(builder.equal(root.get("entityId"), query.entityId()));
            }
            if (query.actorId() != null) {
                predicates.add(builder.equal(root.get("actorId"), query.actorId()));
            }
            if (query.from() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.<Instant>get("occurredAt"), query.from()));
            }
            if (query.to() != null) {
                predicates.add(builder.lessThan(root.<Instant>get("occurredAt"), query.to()));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
