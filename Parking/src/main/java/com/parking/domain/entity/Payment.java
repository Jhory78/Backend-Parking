package com.parking.domain.entity;

import com.parking.domain.exception.ChargeNotAvailableException;
import com.parking.domain.exception.EntryStillActiveException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * Payment of the charge of a stay (RF-30): plate, amount and method. One per entry.
 */
@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "entry_id", nullable = false, unique = true)
    private VehicleEntry entry;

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

    /**
     * The amount is not typed by the operator: it is the charge calculated at the exit.
     *
     * @throws EntryStillActiveException   when the vehicle has not left yet.
     * @throws ChargeNotAvailableException when the entry was closed before rates existed.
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
        payment.plate = entry.getPlate();
        payment.amount = entry.getCharge().amount();
        payment.method = method;
        payment.paidAt = paidAt;
        payment.registeredBy = registeredBy;
        return payment;
    }
}
