package com.parking.application.usecase;

import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.in.RegisterPaymentCommand;
import com.parking.application.port.in.RegisterPaymentUseCase;
import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.application.port.out.UserRepositoryPort;
import com.parking.application.port.out.VehicleEntryRepositoryPort;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.exception.EntryNotFoundException;
import com.parking.domain.exception.PaymentAlreadyRegisteredException;
import com.parking.domain.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

/**
 * RF-30: payment of the charge calculated at the exit. Recorded in the audit log.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentService implements RegisterPaymentUseCase {

    private final PaymentRepositoryPort paymentRepository;
    private final VehicleEntryRepositoryPort entryRepository;
    private final UserRepositoryPort userRepository;
    private final RecordAuditEventUseCase auditLog;
    private final Clock clock;

    @Override
    public Payment registerPayment(RegisterPaymentCommand command) {
        VehicleEntry entry = entryRepository.findById(command.entryId()).orElseThrow(EntryNotFoundException::new);
        if (paymentRepository.existsByEntryId(entry.getId())) {
            throw new PaymentAlreadyRegisteredException();
        }
        User operator = userRepository.findById(command.operatorId()).orElseThrow(UserNotFoundException::new);

        Payment payment = paymentRepository.save(Payment.register(
                entry, command.method(), clock.instant().truncatedTo(ChronoUnit.SECONDS), operator));

        auditLog.record(AuditEvent.of(AuditAction.PAYMENT_REGISTERED, AuditEntityType.PAYMENT, payment.getId())
                .after(AuditEvent.values("entryId", entry.getId(), "plate", payment.getPlate(),
                        "amount", payment.getAmount(), "method", payment.getMethod()))
                .by(AuditActor.of(operator)));
        return payment;
    }
}
