package com.parking.application.usecase;

import com.parking.domain.entity.AccessToken;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.Role;
import com.parking.domain.entity.User;
import com.parking.domain.exception.AccountDisabledException;
import com.parking.domain.exception.InvalidCredentialsException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Login use case with fake adapters: neither Spring Security nor JWT are needed.
 */
class AuthServiceTest {

    private static final User ANA = User.create("Ana", "ana@parking.com", "hash", Role.OPERATOR);

    private final List<AuditEvent> auditLog = new ArrayList<>();

    private final AuthService authService = new AuthService(
            (email, password) -> {
                if (email.equals("ana@parking.com") && password.equals("secret1")) {
                    return ANA;
                }
                if (email.equals("old@parking.com") && password.equals("secret1")) {
                    throw new AccountDisabledException();
                }
                throw new InvalidCredentialsException();
            },
            user -> new AccessToken("token-for-" + user.getEmail(), Duration.ofHours(1)),
            auditLog::add);

    @Test
    void issuesATokenForValidCredentials() {
        AccessToken token = authService.login("  ana@parking.com ", "secret1");

        assertThat(token.value()).isEqualTo("token-for-ana@parking.com");
        assertThat(token.expiresIn()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void propagatesInvalidCredentials() {
        assertThatThrownBy(() -> authService.login("ana@parking.com", "wrong"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Credenciales inválidas");
    }

    @Test
    void successfulLoginIsAuditedWithTheAccountAsActor() {
        authService.login("ana@parking.com", "secret1");

        assertThat(auditLog).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo(AuditAction.LOGIN_SUCCEEDED);
            assertThat(event.actor()).isEqualTo(new AuditActor(null, "ana@parking.com"));
        });
    }

    @Test
    void failedLoginsAreAuditedWithTheTriedEmailAndTheReason() {
        assertThatThrownBy(() -> authService.login(" ana@parking.com ", "wrong"))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> authService.login("old@parking.com", "secret1"))
                .isInstanceOf(AccountDisabledException.class);

        assertThat(auditLog).extracting(AuditEvent::action).containsOnly(AuditAction.LOGIN_FAILED);
        assertThat(auditLog).extracting(AuditEvent::actor).containsExactly(
                new AuditActor(null, "ana@parking.com"), new AuditActor(null, "old@parking.com"));
        assertThat(auditLog).extracting(AuditEvent::newValue).containsExactly(
                "reason=INVALID_CREDENTIALS", "reason=ACCOUNT_DISABLED");
    }
}
