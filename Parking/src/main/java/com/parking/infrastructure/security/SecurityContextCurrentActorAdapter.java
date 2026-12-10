package com.parking.infrastructure.security;

import com.parking.application.port.out.CurrentActorPort;
import com.parking.domain.entity.AuditActor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Reads the account of the current request from the security context, filled by {@link JwtAuthenticationFilter}.
 */
@Component
public class SecurityContextCurrentActorAdapter implements CurrentActorPort {

    @Override
    public Optional<AuditActor> currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
            return Optional.of(new AuditActor(user.getId(), user.getUsername()));
        }
        return Optional.empty();
    }
}
