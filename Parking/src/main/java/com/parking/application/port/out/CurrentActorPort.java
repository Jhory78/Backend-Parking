package com.parking.application.port.out;

import com.parking.domain.entity.AuditActor;

import java.util.Optional;

/**
 * Account that made the current request, so use cases do not need to receive it in every call.
 */
public interface CurrentActorPort {

    /** Empty when nobody is authenticated (login, startup tasks, tests that call a use case directly). */
    Optional<AuditActor> currentActor();
}
