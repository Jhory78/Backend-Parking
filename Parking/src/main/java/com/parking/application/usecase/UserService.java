package com.parking.application.usecase;

import com.parking.application.port.in.ChangeUserStatusUseCase;
import com.parking.application.port.in.CreateUserCommand;
import com.parking.application.port.in.CreateUserUseCase;
import com.parking.application.port.in.FindUsersUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.in.UpdateUserCommand;
import com.parking.application.port.in.UpdateUserUseCase;
import com.parking.application.port.out.PasswordHasherPort;
import com.parking.application.port.out.UserRepositoryPort;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.User;
import com.parking.domain.entity.UserStatus;
import com.parking.domain.exception.EmailAlreadyInUseException;
import com.parking.domain.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Account use cases (RF-43, RF-44, RF-45). Every change is recorded in the audit log.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class UserService implements CreateUserUseCase, UpdateUserUseCase, ChangeUserStatusUseCase, FindUsersUseCase {

    private final UserRepositoryPort userRepository;
    private final PasswordHasherPort passwordHasher;
    private final RecordAuditEventUseCase auditLog;

    @Override
    public User createUser(CreateUserCommand command) {
        if (userRepository.existsByEmail(command.email())) {
            throw new EmailAlreadyInUseException();
        }

        User user = User.create(
                command.name(),
                command.email(),
                passwordHasher.hash(command.password()),
                command.roleOrDefault());

        User savedUser = userRepository.save(user);
        auditLog.record(AuditEvent.of(AuditAction.USER_CREATED, AuditEntityType.USER, savedUser.getId())
                .after(profile(savedUser)));
        return savedUser;
    }

    @Override
    public User updateUser(Long userId, UpdateUserCommand command) {
        User user = getUserOrThrow(userId);
        ensureEmailIsAvailable(command.email(), userId);
        Map<String, Object> before = profile(user);

        user.updateProfile(command.name(), command.email());
        Map<String, Object> after = profile(user);
        if (command.hasNewPassword()) {
            user.changePassword(passwordHasher.hash(command.newPassword()));
            // Only the fact: the log never stores passwords or their hashes
            after.put("passwordChanged", true);
        }

        User savedUser = userRepository.save(user);
        auditLog.record(AuditEvent.of(AuditAction.USER_UPDATED, AuditEntityType.USER, userId).changes(before, after));
        return savedUser;
    }

    @Override
    public User changeStatus(Long userId, UserStatus newStatus, Long actorId) {
        User user = getUserOrThrow(userId);
        UserStatus oldStatus = user.getStatus();

        if (newStatus == UserStatus.ACTIVE) {
            user.activate();
        } else {
            user.deactivateBy(actorId);
        }

        User savedUser = userRepository.save(user);
        auditLog.record(AuditEvent.of(AuditAction.USER_STATUS_CHANGED, AuditEntityType.USER, userId)
                .before(AuditEvent.values("status", oldStatus))
                .after(AuditEvent.values("status", savedUser.getStatus())));
        return savedUser;
    }

    @Override
    @Transactional(readOnly = true)
    public List<User> findAllUsers() {
        return userRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public User findUserById(Long userId) {
        return getUserOrThrow(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<User> findUserByEmail(String email) {
        return userRepository.findByEmail(email);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsUserWithEmail(String email) {
        return userRepository.existsByEmail(email);
    }

    /** Audited fields of an account, in a mutable map. */
    private static Map<String, Object> profile(User user) {
        return AuditEvent.values("name", user.getName(), "email", user.getEmail(),
                "role", user.getRole(), "status", user.getStatus());
    }

    private User getUserOrThrow(Long userId) {
        return userRepository.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private void ensureEmailIsAvailable(String email, Long ownerId) {
        userRepository.findByEmail(email)
                .filter(existingUser -> !existingUser.getId().equals(ownerId))
                .ifPresent(existingUser -> {
                    throw new EmailAlreadyInUseException();
                });
    }
}
