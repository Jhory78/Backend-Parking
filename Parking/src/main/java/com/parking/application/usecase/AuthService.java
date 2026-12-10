package com.parking.application.usecase;

import com.parking.application.port.in.LoginUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.out.AccessTokenIssuerPort;
import com.parking.application.port.out.CredentialsAuthenticatorPort;
import com.parking.domain.entity.AccessToken;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.User;
import com.parking.domain.exception.AccountDisabledException;
import com.parking.domain.exception.InvalidCredentialsException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Login with email and password (RF-40). Credentials and account status are
 * validated by the {@link CredentialsAuthenticatorPort} (RF-41). This class does
 * not know Spring Security nor JWT.
 * <p>
 * Successful and failed logins are recorded in the audit log. Nobody is authenticated yet,
 * so the actor is the account that logs in, or the email that was tried.
 */
@Service
@RequiredArgsConstructor
public class AuthService implements LoginUseCase {

    private final CredentialsAuthenticatorPort credentialsAuthenticator;
    private final AccessTokenIssuerPort accessTokenIssuer;
    private final RecordAuditEventUseCase auditLog;

    @Override
    public AccessToken login(String email, String password) {
        String trimmedEmail = email.trim();
        User user;
        try {
            user = credentialsAuthenticator.authenticate(trimmedEmail, password);
        } catch (InvalidCredentialsException ex) {
            recordFailedLogin(trimmedEmail, "INVALID_CREDENTIALS");
            throw ex;
        } catch (AccountDisabledException ex) {
            recordFailedLogin(trimmedEmail, "ACCOUNT_DISABLED");
            throw ex;
        }

        AccessToken token = accessTokenIssuer.issueFor(user);
        auditLog.record(AuditEvent.of(AuditAction.LOGIN_SUCCEEDED, AuditEntityType.USER, user.getId())
                .by(AuditActor.of(user)));
        return token;
    }

    private void recordFailedLogin(String email, String reason) {
        auditLog.record(AuditEvent.of(AuditAction.LOGIN_FAILED, null, null)
                .after(AuditEvent.values("reason", reason))
                .by(new AuditActor(null, email)));
    }
}
