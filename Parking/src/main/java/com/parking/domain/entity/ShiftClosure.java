package com.parking.domain.entity;

import com.parking.domain.exception.FieldValidationException;
import com.parking.domain.shift.ShiftSummary;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * The closing of a shift (RF-53). Its totals are a snapshot of the {@link ShiftSummary} when it was closed:
 * a payment voided afterwards does not change them.
 */
@Entity
@Table(name = "shift_closures")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ShiftClosure {

    public static final int NOTES_MAX_LENGTH = 500;
    public static final long CASH_COUNTED_MAX = 1_000_000_000L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "operator_id", nullable = false)
    private User operator;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "closed_at", nullable = false)
    private Instant closedAt;

    @Column(nullable = false)
    private int entries;

    @Column(nullable = false)
    private int exits;

    @Column(name = "cancelled_entries", nullable = false)
    private int cancelledEntries;

    @Column(nullable = false)
    private int payments;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "cash_amount", nullable = false)
    private long cashAmount;

    @Column(name = "card_amount", nullable = false)
    private long cardAmount;

    @Column(name = "transfer_amount", nullable = false)
    private long transferAmount;

    @Column(name = "voided_payments", nullable = false)
    private int voidedPayments;

    @Column(name = "voided_amount", nullable = false)
    private long voidedAmount;

    /** Cash the operator counted and handed in; null when not declared. */
    @Column(name = "cash_counted")
    private Long cashCounted;

    @Column(length = NOTES_MAX_LENGTH)
    private String notes;

    /**
     * @param summary     the shift up to now; must have movements.
     * @param cashCounted cash the operator counted; null when not declared.
     * @param notes       optional, trimmed; blank becomes null.
     * @throws FieldValidationException when the cash is negative or too large, or the notes are too long.
     */
    public static ShiftClosure close(User operator, ShiftSummary summary, Long cashCounted, String notes) {
        if (summary.isEmpty()) {
            throw new IllegalArgumentException("A shift without movements cannot be closed");
        }
        if (cashCounted != null && (cashCounted < 0 || cashCounted > CASH_COUNTED_MAX)) {
            throw new FieldValidationException("cashCounted", "El efectivo contado debe estar entre $0 y $1.000.000.000");
        }
        String trimmedNotes = notes == null || notes.isBlank() ? null : notes.strip();
        if (trimmedNotes != null && trimmedNotes.length() > NOTES_MAX_LENGTH) {
            throw new FieldValidationException("notes",
                    "Las observaciones no pueden superar %d caracteres".formatted(NOTES_MAX_LENGTH));
        }

        ShiftClosure closure = new ShiftClosure();
        closure.operator = operator;
        closure.startedAt = summary.startedAt();
        closure.closedAt = summary.endedAt();
        closure.entries = summary.entries();
        closure.exits = summary.exits();
        closure.cancelledEntries = summary.cancelledEntries();
        closure.payments = summary.paymentCount();
        closure.totalAmount = summary.totalAmount();
        closure.cashAmount = amountOf(summary, PaymentMethod.CASH);
        closure.cardAmount = amountOf(summary, PaymentMethod.CARD);
        closure.transferAmount = amountOf(summary, PaymentMethod.TRANSFER);
        closure.voidedPayments = summary.voidedPayments();
        closure.voidedAmount = summary.voidedAmount();
        closure.cashCounted = cashCounted;
        closure.notes = trimmedNotes;
        return closure;
    }

    /** Counted minus expected cash: negative when money is missing. Null when the cash was not declared. */
    public Long cashDifference() {
        return cashCounted == null ? null : cashCounted - cashAmount;
    }

    private static long amountOf(ShiftSummary summary, PaymentMethod method) {
        return summary.byPaymentMethod().stream()
                .filter(total -> total.method() == method)
                .mapToLong(ShiftSummary.MethodTotal::amount)
                .sum();
    }
}
