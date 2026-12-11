package com.parking.domain.entity;

import com.parking.domain.exception.ChargeNotAvailableException;
import com.parking.domain.exception.EntryStillActiveException;
import com.parking.domain.exception.FieldValidationException;
import com.parking.domain.exception.PaymentAlreadyVoidedException;
import jakarta.persistence.Column;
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
 * Payments are never deleted. A wrong one is voided (RF-32) and kept with who voided it, when and why;
 * the entry can then be paid again. An entry has at most one valid payment.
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
     * Same as the entry id while the payment is valid and null once voided. Its UNIQUE constraint keeps one
     * valid payment per entry, even when two are registered at the same time.
     */
    @Getter(AccessLevel.NONE)
    @Column(name = "active_entry_id", unique = true)
    private Long activeEntryId;

    @Column(nullable = false, length = 10)
    private String plate;

    /** Whole Colombian pesos: always the amount calculated at the exit. */
    @Column(nullable = false)
    private long amount;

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
     * The amount is not typed by the operator: it is the charge calculated at the exit.
     *
     * @throws EntryStillActiveException   when the vehicle has not left yet.
     * @throws ChargeNotAvailableException when the entry has no charge (cancelled, or closed before rates existed).
     */
    public static Payment register(VehicleEntry entry, PaymentMethod method, Instant paidAt, User registeredBy) {
        if (entry.isActive()) {
            throw new EntryStillActiveException(entry.getPlate());
        }
        if (entry.getCharge() == null) {
            throw new ChargeNotAvailableException();
        }
        Payment payment = new Payment();
        payment.entry = entry;
        payment.activeEntryId = entry.getId();
        payment.plate = entry.getPlate();
        payment.amount = entry.getCharge().amount();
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
}
