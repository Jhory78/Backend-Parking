package com.parking.domain.entity;

import com.parking.domain.exception.FieldValidationException;
import com.parking.domain.exception.PaymentAlreadyVoidedException;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Payment of the charge of a stay (RF-30): plate, amount and method.
 * <p>
 * Since RF-56 the vehicle pays before leaving: first its stay, and then every extra time it stays more than
 * {@link StayBilling#EXIT_GRACE} after a payment. Each payment covers {@code chargedFrom} to {@code chargedUntil}.
 * <p>
 * Payments are never deleted. A wrong one is voided (RF-32) and kept with who voided it, when and why;
 * the entry can then be paid again.
 */
@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    public static final int VOID_REASON_MIN_LENGTH = 5;
    public static final int VOID_REASON_MAX_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "entry_id", nullable = false)
    private VehicleEntry entry;

    /**
     * Same as the entry id while the payment is valid and null once voided. UNIQUE with {@code chargedFrom}: two
     * valid payments of the same entry cannot cover the same time, even when registered at the same moment.
     */
    @Getter(AccessLevel.NONE)
    @Column(name = "active_entry_id", unique = true)
    private Long activeEntryId;

    @Column(nullable = false, length = 10)
    private String plate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentKind kind;

    /** RF-56: the entry for the stay, the previous payment for extra time. */
    @Column(name = "charged_from", nullable = false)
    private Instant chargedFrom;

    /** RF-56: the payment, or the exit for stays that left before paying (before RF-56). */
    @Column(name = "charged_until", nullable = false)
    private Instant chargedUntil;

    /** How much was charged and why; the amount is in whole Colombian pesos and is never typed by the operator. */
    @Embedded
    @AttributeOverride(name = "amount", column = @Column(name = "amount", nullable = false))
    private Charge charge;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Column(name = "paid_at", nullable = false)
    private Instant paidAt;

    @ManyToOne(optional = false)
    @JoinColumn(name = "registered_by_id", nullable = false)
    private User registeredBy;

    /** RF-32: null while the payment is valid. */
    @Column(name = "voided_at")
    private Instant voidedAt;

    @ManyToOne
    @JoinColumn(name = "voided_by_id")
    private User voidedBy;

    @Column(name = "void_reason", length = VOID_REASON_MAX_LENGTH)
    private String voidReason;

    /**
     * @param due what the entry owes at {@code paidAt}, from {@link StayBilling#amountDue}.
     */
    public static Payment register(VehicleEntry entry, AmountDue due, PaymentMethod method, Instant paidAt,
                                   User registeredBy) {
        Payment payment = new Payment();
        payment.entry = entry;
        payment.activeEntryId = entry.getId();
        payment.plate = entry.getPlate();
        payment.kind = due.kind();
        payment.chargedFrom = due.chargedFrom();
        payment.chargedUntil = due.chargedUntil();
        payment.charge = due.charge();
        payment.method = method;
        payment.paidAt = paidAt;
        payment.registeredBy = registeredBy;
        return payment;
    }

    /**
     * RF-32: the payment stops counting and the entry has to be paid again.
     *
     * @param reason why it is voided; kept with the payment and in the audit log (RF-33).
     * @throws PaymentAlreadyVoidedException when it was already voided.
     * @throws FieldValidationException      when the reason is too short or too long.
     */
    public void voidBy(User admin, String reason, Instant voidedAt) {
        if (isVoided()) {
            throw new PaymentAlreadyVoidedException(id);
        }
        String trimmedReason = reason == null ? "" : reason.strip();
        if (trimmedReason.length() < VOID_REASON_MIN_LENGTH || trimmedReason.length() > VOID_REASON_MAX_LENGTH) {
            throw new FieldValidationException("reason", "La justificación debe tener entre %d y %d caracteres"
                    .formatted(VOID_REASON_MIN_LENGTH, VOID_REASON_MAX_LENGTH));
        }
        this.voidedAt = voidedAt;
        this.voidedBy = admin;
        this.voidReason = trimmedReason;
        this.activeEntryId = null;
    }

    public boolean isVoided() {
        return voidedAt != null;
    }

    /** Whole Colombian pesos. */
    public long getAmount() {
        return charge.amount();
    }
}
