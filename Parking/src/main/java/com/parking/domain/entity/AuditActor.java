package com.parking.domain.entity;

/**
 * Account that performed an audited operation.
 *
 * @param id    null when the account is unknown (a failed login).
 * @param email copied into the log, so it still says who it was if the account changes later.
 */
public record AuditActor(Long id, String email) {

    public static AuditActor of(User user) {
        return new AuditActor(user.getId(), user.getEmail());
    }
}
