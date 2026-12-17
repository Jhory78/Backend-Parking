package com.parking.domain.entity;

import com.parking.domain.exception.EntryNotActiveException;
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

import java.time.Duration;
import java.time.Instant;

/**
 * Stay of a vehicle in the parking lot, from its entry to its exit (RF-05, RF-10).
 * Records are never deleted: they are the entry history.
 */
@Entity
@Table(name = "vehicle_entries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VehicleEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 10)
    private String plate;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false, length = 20)
    private VehicleType vehicleType;

    @ManyToOne(optional = false)
    @JoinColumn(name = "space_id", nullable = false)
    private ParkingSpace space;

    @Column(name = "entry_time", nullable = false)
    private Instant entryTime;

    @Column(name = "exit_time")
    private Instant exitTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EntryStatus status;

    /**
     * Same as {@link #plate} while the entry is active and null once closed. Its UNIQUE
     * constraint stops a plate from having two active entries (RF-11), even under concurrency.
     */
    @Getter(AccessLevel.NONE)
    @Column(name = "active_plate", unique = true, length = 10)
    private String activePlate;

    /** Null in the entries stored before this was recorded. */
    @ManyToOne
    @JoinColumn(name = "registered_by_id")
    private User registeredBy;

    /** RF-53: who registered the exit; null while inside, when cancelled, and in exits older than Sprint 5. */
    @ManyToOne
    @JoinColumn(name = "exit_registered_by_id")
    private User exitRegisteredBy;

    /**
     * RF-28, RF-56: charge of the stay, set when it is paid (before the exit). Null until then, when that payment
     * is voided while the vehicle is inside, and in the entries closed before rates existed. Entries closed before
     * RF-56 got it at their exit.
     */
    @Embedded
    private Charge charge;

    /** RF-05, RF-10: the vehicle enters and parks in {@code space}, already assigned to it. */
    public static VehicleEntry register(LicensePlate plate, VehicleType vehicleType, ParkingSpace space,
                                        Instant entryTime, User registeredBy) {
        if (space.getVehicleType() != vehicleType) {
            throw new IllegalArgumentException(
                    "Space %s is not for %s".formatted(space.getCode(), vehicleType));
        }
        VehicleEntry entry = new VehicleEntry();
        entry.plate = plate.value();
        entry.vehicleType = vehicleType;
        entry.space = space;
        entry.entryTime = entryTime;
        entry.status = EntryStatus.ACTIVE;
        entry.activePlate = plate.value();
        entry.registeredBy = registeredBy;
        return entry;
    }

    /**
     * The vehicle leaves (RF-25). Since RF-56 it pays before, so the charge is already set.
     *
     * @param operator who registers the exit (RF-53); null when unknown.
     */
    public void close(Instant exitTime, User operator) {
        if (!isActive()) {
            throw new IllegalStateException("Entry %d is already closed".formatted(id));
        }
        if (exitTime.isBefore(entryTime)) {
            throw new IllegalArgumentException("Exit time is before the entry time");
        }
        this.exitTime = exitTime;
        this.status = EntryStatus.CLOSED;
        this.activePlate = null;
        this.exitRegisteredBy = operator;
    }

    /** RF-56: the stay was paid while the vehicle is inside; {@code stayCharge} is what that payment covers. */
    public void chargeStay(Charge stayCharge) {
        if (!isActive()) {
            throw new IllegalStateException("Entry %d is not active".formatted(id));
        }
        this.charge = stayCharge;
    }

    /** RF-32, RF-56: the payment of the stay was voided while the vehicle is inside; it is charged again. */
    public void clearStayCharge() {
        if (isActive()) {
            this.charge = null;
        }
    }

    /**
     * The entry was a mistake (e.g. a plate misread by the OCR): it ends without a charge.
     *
     * @throws EntryNotActiveException when the vehicle already left or the entry was already cancelled.
     */
    public void cancel(Instant cancelledAt) {
        if (!isActive()) {
            throw new EntryNotActiveException(plate);
        }
        this.exitTime = cancelledAt.isBefore(entryTime) ? entryTime : cancelledAt;
        this.status = EntryStatus.CANCELLED;
        this.activePlate = null;
    }

    /** Whole minutes between entry and exit; null while the vehicle is inside. */
    public Long durationMinutes() {
        return exitTime == null ? null : Duration.between(entryTime, exitTime).toMinutes();
    }

    public boolean isActive() {
        return status == EntryStatus.ACTIVE;
    }
}
