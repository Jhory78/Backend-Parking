package com.parking.domain.report;

import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.PaymentStatus;
import com.parking.domain.entity.StayBilling;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.entity.VehicleType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * RF-49: how many vehicles were served in a period and which ones. A vehicle counts on the day it came in;
 * cancelled entries (registered by mistake) are not vehicles served and are only counted apart.
 *
 * @param totalEntries       entries that were not cancelled.
 * @param uniqueVehicles     distinct plates among them.
 * @param stillInside        of them, the ones whose vehicle has not left yet.
 * @param averageStayMinutes over the vehicles that already left; null when none left.
 * @param days               every day of the period, also those without entries.
 * @param entries            the detail, in the order they came in.
 */
public record VehiclesReport(LocalDate from, LocalDate to, String timeZone, Instant generatedAt,
                             int totalEntries, int uniqueVehicles, int cancelledEntries, int stillInside,
                             Long averageStayMinutes, List<VehicleTypeVolume> byVehicleType,
                             List<DayVolume> days, List<ServedVehicle> entries) {

    /** @param percentage share of {@code totalEntries}, with one decimal. */
    public record VehicleTypeVolume(VehicleType vehicleType, int entries, int uniqueVehicles,
                                    Long averageStayMinutes, double percentage) {
    }

    public record DayVolume(LocalDate date, int entries, List<VehicleTypeCount> byVehicleType) {
    }

    public record VehicleTypeCount(VehicleType vehicleType, int entries) {
    }

    /**
     * @param amountCharged what the stay was charged: its valid payments (RF-56: stay and extra time), else the
     *                      unpaid charge; null while the vehicle is inside without paying, and for stays closed
     *                      before rates existed.
     */
    public record ServedVehicle(Long entryId, String plate, VehicleType vehicleType, String space,
                                Instant entryTime, Instant exitTime, Long durationMinutes, EntryStatus status,
                                Long amountCharged, PaymentStatus paymentStatus) {
    }

    /**
     * @param entries        entries with {@code entryTime} inside the period, cancelled ones included.
     * @param paymentsByEntry valid payments of those entries, by entry id.
     */
    public static VehiclesReport of(ReportPeriod period, List<VehicleEntry> entries,
                                    Map<Long, List<Payment>> paymentsByEntry, Instant generatedAt) {
        List<VehicleEntry> served = entries.stream()
                .filter(entry -> entry.getStatus() != EntryStatus.CANCELLED)
                .sorted(Comparator.comparing(VehicleEntry::getEntryTime).thenComparing(VehicleEntry::getId))
                .toList();
        int cancelled = entries.size() - served.size();
        int stillInside = (int) served.stream().filter(VehicleEntry::isActive).count();

        List<VehicleTypeVolume> byType = Arrays.stream(VehicleType.values())
                .map(type -> {
                    List<VehicleEntry> ofType = served.stream().filter(entry -> entry.getVehicleType() == type).toList();
                    return new VehicleTypeVolume(type, ofType.size(), uniquePlates(ofType), averageStay(ofType),
                            percentage(ofType.size(), served.size()));
                })
                .toList();

        List<DayVolume> days = period.days().stream()
                .map(day -> {
                    List<VehicleEntry> ofDay = served.stream()
                            .filter(entry -> period.dateOf(entry.getEntryTime()).equals(day))
                            .toList();
                    List<VehicleTypeCount> counts = Arrays.stream(VehicleType.values())
                            .map(type -> new VehicleTypeCount(type,
                                    (int) ofDay.stream().filter(entry -> entry.getVehicleType() == type).count()))
                            .toList();
                    return new DayVolume(day, ofDay.size(), counts);
                })
                .toList();

        List<ServedVehicle> detail = served.stream()
                .map(entry -> {
                    List<Payment> payments = paymentsByEntry.getOrDefault(entry.getId(), List.of());
                    Long amountCharged = payments.isEmpty()
                            ? (entry.getCharge() == null ? null : entry.getCharge().amount())
                            : Long.valueOf(payments.stream().mapToLong(Payment::getAmount).sum());
                    return new ServedVehicle(entry.getId(), entry.getPlate(), entry.getVehicleType(),
                            entry.getSpace().getCode(), entry.getEntryTime(), entry.getExitTime(),
                            entry.durationMinutes(), entry.getStatus(), amountCharged,
                            PaymentStatus.of(entry, StayBilling.lastPayment(payments).orElse(null)));
                })
                .toList();

        return new VehiclesReport(period.from(), period.to(), period.zone().getId(), generatedAt, served.size(),
                uniquePlates(served), cancelled, stillInside, averageStay(served), byType, days, detail);
    }

    private static int uniquePlates(List<VehicleEntry> entries) {
        return (int) entries.stream().map(VehicleEntry::getPlate).distinct().count();
    }

    private static Long averageStay(List<VehicleEntry> entries) {
        OptionalDouble average = entries.stream()
                .filter(entry -> entry.durationMinutes() != null)
                .mapToLong(VehicleEntry::durationMinutes)
                .average();
        return average.isPresent() ? Math.round(average.getAsDouble()) : null;
    }

    static double percentage(double part, double whole) {
        return whole == 0 ? 0 : Math.round(part * 1000 / whole) / 10.0;
    }
}
