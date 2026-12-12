package com.parking.domain.shift;

import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.PaymentMethod;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.entity.VehicleType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * What an operator did during a shift (RF-53): the entries and exits it registered and the charges it collected.
 * <p>
 * A payment voided later is not money of the shift: it is left out of the totals and counted apart. An entry
 * registered by mistake and cancelled is not a vehicle served: it is counted apart too.
 *
 * @param startedAt     end of the previous closing, or the first movement; null when the shift has no movements.
 * @param endedAt       the closing, or now for the shift still open.
 * @param entries       vehicles that came in, registered by the operator; cancelled entries are not included.
 * @param expectedCash  cash payments: what the operator should hand in.
 * @param movements     entries and exits, oldest first.
 * @param payments      oldest first, voided ones included and flagged.
 */
public record ShiftSummary(Long operatorId, String operatorName, Instant startedAt, Instant endedAt,
                           int entries, int exits, int cancelledEntries, List<VehicleTypeCount> entriesByVehicleType,
                           int paymentCount, long totalAmount, List<MethodTotal> byPaymentMethod,
                           int voidedPayments, long voidedAmount, long expectedCash,
                           List<Movement> movements, List<PaymentLine> payments) {

    public enum MovementType { ENTRY, EXIT }

    public record VehicleTypeCount(VehicleType vehicleType, int entries) {
    }

    public record MethodTotal(PaymentMethod method, long amount, int payments) {
    }

    /**
     * @param cancelled     an entry that was later cancelled (registered by mistake).
     * @param amountCharged for exits: the charge calculated; null for entries.
     */
    public record Movement(Instant at, MovementType type, Long entryId, String plate, VehicleType vehicleType,
                           String space, boolean cancelled, Long amountCharged) {
    }

    public record PaymentLine(Long paymentId, Instant paidAt, String plate, PaymentMethod method, long amount,
                              boolean voided) {
    }

    /**
     * @param start      start of the shift; null when it starts at the first movement found.
     * @param registered entries the operator registered during the shift, cancelled ones included.
     * @param exited     exits the operator registered during the shift.
     * @param payments   payments the operator registered during the shift, voided ones included.
     */
    public static ShiftSummary of(User operator, Instant start, Instant end, List<VehicleEntry> registered,
                                  List<VehicleEntry> exited, List<Payment> payments) {
        List<Movement> movements = new ArrayList<>();
        for (VehicleEntry entry : registered) {
            movements.add(new Movement(entry.getEntryTime(), MovementType.ENTRY, entry.getId(), entry.getPlate(),
                    entry.getVehicleType(), entry.getSpace().getCode(), entry.getStatus() == EntryStatus.CANCELLED,
                    null));
        }
        for (VehicleEntry entry : exited) {
            movements.add(new Movement(entry.getExitTime(), MovementType.EXIT, entry.getId(), entry.getPlate(),
                    entry.getVehicleType(), entry.getSpace().getCode(), false,
                    entry.getCharge() == null ? null : entry.getCharge().amount()));
        }
        movements.sort(Comparator.comparing(Movement::at).thenComparing(Movement::type));

        List<PaymentLine> lines = payments.stream()
                .sorted(Comparator.comparing(Payment::getPaidAt).thenComparing(Payment::getId))
                .map(payment -> new PaymentLine(payment.getId(), payment.getPaidAt(), payment.getPlate(),
                        payment.getMethod(), payment.getAmount(), payment.isVoided()))
                .toList();
        List<PaymentLine> valid = lines.stream().filter(line -> !line.voided()).toList();
        List<PaymentLine> voided = lines.stream().filter(PaymentLine::voided).toList();

        List<VehicleEntry> served = registered.stream()
                .filter(entry -> entry.getStatus() != EntryStatus.CANCELLED)
                .toList();
        List<VehicleTypeCount> byType = Arrays.stream(VehicleType.values())
                .map(type -> new VehicleTypeCount(type,
                        (int) served.stream().filter(entry -> entry.getVehicleType() == type).count()))
                .toList();
        List<MethodTotal> byMethod = Arrays.stream(PaymentMethod.values())
                .map(method -> {
                    List<PaymentLine> ofMethod = valid.stream().filter(line -> line.method() == method).toList();
                    return new MethodTotal(method, sum(ofMethod), ofMethod.size());
                })
                .toList();
        long expectedCash = byMethod.stream()
                .filter(total -> total.method() == PaymentMethod.CASH)
                .mapToLong(MethodTotal::amount)
                .sum();

        Instant startedAt = start;
        if (startedAt == null) {
            startedAt = earliest(movements, lines);
        }
        return new ShiftSummary(operator.getId(), operator.getName(), startedAt, end, served.size(), exited.size(),
                registered.size() - served.size(), byType, valid.size(), sum(valid), byMethod, voided.size(),
                sum(voided), expectedCash, List.copyOf(movements), lines);
    }

    /** Nothing to close: no entries, exits or payments. */
    public boolean isEmpty() {
        return movements.isEmpty() && payments.isEmpty();
    }

    private static long sum(List<PaymentLine> lines) {
        return lines.stream().mapToLong(PaymentLine::amount).sum();
    }

    private static Instant earliest(List<Movement> movements, List<PaymentLine> payments) {
        Instant first = movements.isEmpty() ? null : movements.getFirst().at();
        for (PaymentLine payment : payments) {
            if (first == null || payment.paidAt().isBefore(first)) {
                first = payment.paidAt();
            }
        }
        return first;
    }
}
