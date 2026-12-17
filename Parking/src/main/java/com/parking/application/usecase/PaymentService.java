package com.parking.application.usecase;

import com.parking.application.port.in.FindPaymentsUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.in.RegisterPaymentCommand;
import com.parking.application.port.in.RegisterPaymentUseCase;
import com.parking.application.port.in.SpaceAllocationUseCase;
import com.parking.application.port.in.VoidPaymentCommand;
import com.parking.application.port.in.VoidPaymentUseCase;
import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.application.port.out.UserRepositoryPort;
import com.parking.application.port.out.VehicleEntryRepositoryPort;
import com.parking.domain.entity.AmountDue;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.PaymentKind;
import com.parking.domain.entity.StayBilling;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.exception.ChargeNotAvailableException;
import com.parking.domain.exception.EntryNotFoundException;
import com.parking.domain.exception.NotLastPaymentException;
import com.parking.domain.exception.PaymentAlreadyRegisteredException;
import com.parking.domain.exception.PaymentNotFoundException;
import com.parking.domain.exception.UserNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Payments: registering what an entry owes (RF-30), before its exit (RF-56), voiding a wrong one (RF-32) and
 * reading one for its receipt (RF-31). Changes are recorded in the audit log (RF-33).
 * <p>
 * A vehicle that left before RF-56 without paying still holds its space; its payment frees it (RF-34).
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
    private final TariffRepositoryPort tariffRepository;
    private final RecordAuditEventUseCase auditLog;
    private final Clock clock;

    @Override
    public Payment registerPayment(RegisterPaymentCommand command) {
        VehicleEntry entry = entryRepository.findById(command.entryId()).orElseThrow(EntryNotFoundException::new);
        if (entry.getStatus() == EntryStatus.CANCELLED) {
            throw new ChargeNotAvailableException();
        }
        List<Payment> validPayments = paymentRepository.findValidByEntryIds(List.of(entry.getId()));
        Instant paidAt = now();
        AmountDue due = StayBilling.amountDue(entry, validPayments, tariffRepository.load(), paidAt)
                .orElseThrow(() -> validPayments.isEmpty()
                        ? new ChargeNotAvailableException()
                        : new PaymentAlreadyRegisteredException());
        User operator = userRepository.findById(command.operatorId()).orElseThrow(UserNotFoundException::new);

        Payment payment = paymentRepository.save(Payment.register(entry, due, command.method(), paidAt, operator));
        boolean spaceReleased = false;
        if (entry.isActive()) {
            if (due.kind() == PaymentKind.STAY) {
                entry.chargeStay(due.charge());
                entryRepository.save(entry);
            }
        } else {
            // RF-34: it left before RF-56 without paying; its space is free only once the charge is paid
            spaceReleased = spaceAllocation.releaseHeldBy(entry);
        }

        auditLog.record(AuditEvent.of(AuditAction.PAYMENT_REGISTERED, AuditEntityType.PAYMENT, payment.getId())
                .after(AuditEvent.values("entryId", entry.getId(), "plate", payment.getPlate(),
                        "kind", payment.getKind(), "chargedFrom", payment.getChargedFrom(),
                        "chargedUntil", payment.getChargedUntil(), "amount", payment.getAmount(),
                        "method", payment.getMethod(), "space", entry.getSpace().getCode(),
                        "spaceReleased", spaceReleased))
                .by(AuditActor.of(operator)));
        return payment;
    }

    @Override
    public Payment voidPayment(VoidPaymentCommand command) {
        Payment payment = paymentRepository.findById(command.paymentId()).orElseThrow(PaymentNotFoundException::new);
        User admin = userRepository.findById(command.adminId()).orElseThrow(UserNotFoundException::new);
        VehicleEntry entry = payment.getEntry();
        if (!payment.isVoided()) {
            // RF-56: voided from the last one, so the time the payments cover has no gaps
            Payment lastPayment = StayBilling.lastPayment(paymentRepository.findValidByEntryIds(List.of(entry.getId())))
                    .orElseThrow();
            if (!lastPayment.getId().equals(payment.getId())) {
                throw new NotLastPaymentException();
            }
        }

        payment.voidBy(admin, command.reason(), now());
        Payment voidedPayment = paymentRepository.save(payment);
        if (voidedPayment.getKind() == PaymentKind.STAY && entry.isActive()) {
            // RF-56: still inside, it pays its stay again, recalculated at the new payment
            entry.clearStayCharge();
            entryRepository.save(entry);
        }

        // RF-33: everything needed to know what was voided, by whom and why
        auditLog.record(AuditEvent.of(AuditAction.PAYMENT_VOIDED, AuditEntityType.PAYMENT, voidedPayment.getId())
                .before(AuditEvent.values(STATUS, "PAID", "entryId", voidedPayment.getEntry().getId(),
                        "plate", voidedPayment.getPlate(), "kind", voidedPayment.getKind(),
                        "amount", voidedPayment.getAmount(),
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
