package com.parking.application.usecase;

import com.parking.application.port.in.FindPaymentsUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.in.RegisterPaymentCommand;
import com.parking.application.port.in.RegisterPaymentUseCase;
import com.parking.application.port.in.SpaceAllocationUseCase;
import com.parking.application.port.in.VoidPaymentCommand;
import com.parking.application.port.in.VoidPaymentUseCase;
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
import com.parking.domain.exception.PaymentNotFoundException;
import com.parking.domain.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Payments: registering the charge calculated at the exit (RF-30), which frees the space (RF-34), voiding a
 * wrong one (RF-32) and reading one for its receipt (RF-31). Changes are recorded in the audit log (RF-33).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentService implements RegisterPaymentUseCase, VoidPaymentUseCase, FindPaymentsUseCase {

    private static final String STATUS = "status";

    private final PaymentRepositoryPort paymentRepository;
    private final VehicleEntryRepositoryPort entryRepository;
    private final UserRepositoryPort userRepository;
    private final SpaceAllocationUseCase spaceAllocation;
    private final RecordAuditEventUseCase auditLog;
    private final Clock clock;

    @Override
    public Payment registerPayment(RegisterPaymentCommand command) {
        VehicleEntry entry = entryRepository.findById(command.entryId()).orElseThrow(EntryNotFoundException::new);
        if (paymentRepository.existsValidByEntryId(entry.getId())) {
            throw new PaymentAlreadyRegisteredException();
        }
        User operator = userRepository.findById(command.operatorId()).orElseThrow(UserNotFoundException::new);

        Payment payment = paymentRepository.save(Payment.register(entry, command.method(), now(), operator));
        // RF-34: the vehicle left at the exit, but its space is free only once the charge is paid
        boolean spaceReleased = spaceAllocation.releaseHeldBy(entry);

        auditLog.record(AuditEvent.of(AuditAction.PAYMENT_REGISTERED, AuditEntityType.PAYMENT, payment.getId())
                .after(AuditEvent.values("entryId", entry.getId(), "plate", payment.getPlate(),
                        "amount", payment.getAmount(), "method", payment.getMethod(),
                        "space", entry.getSpace().getCode(), "spaceReleased", spaceReleased))
                .by(AuditActor.of(operator)));
        return payment;
    }

    @Override
    public Payment voidPayment(VoidPaymentCommand command) {
        Payment payment = paymentRepository.findById(command.paymentId()).orElseThrow(PaymentNotFoundException::new);
        User admin = userRepository.findById(command.adminId()).orElseThrow(UserNotFoundException::new);

        payment.voidBy(admin, command.reason(), now());
        Payment voidedPayment = paymentRepository.save(payment);

        // RF-33: everything needed to know what was voided, by whom and why
        auditLog.record(AuditEvent.of(AuditAction.PAYMENT_VOIDED, AuditEntityType.PAYMENT, voidedPayment.getId())
                .before(AuditEvent.values(STATUS, "PAID", "entryId", voidedPayment.getEntry().getId(),
                        "plate", voidedPayment.getPlate(), "amount", voidedPayment.getAmount(),
                        "method", voidedPayment.getMethod(), "paidAt", voidedPayment.getPaidAt(),
                        "registeredBy", voidedPayment.getRegisteredBy().getEmail()))
                .after(AuditEvent.values(STATUS, "VOIDED", "voidedAt", voidedPayment.getVoidedAt(),
                        "reason", voidedPayment.getVoidReason()))
                .by(AuditActor.of(admin)));
        return voidedPayment;
    }

    @Override
    @Transactional(readOnly = true)
    public Payment findPayment(Long paymentId) {
        return paymentRepository.findById(paymentId).orElseThrow(PaymentNotFoundException::new);
    }

    /** Whole seconds, like the other times of the API. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
