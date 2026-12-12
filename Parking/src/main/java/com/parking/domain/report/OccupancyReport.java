package com.parking.domain.report;

import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.VehicleEntry;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * RF-50: how full the parking lot was during a period, to find its peak hours and busiest days.
 * <p>
 * The period is cut into one-hour slots (in the time zone of the parking lot) up to the time of the report.
 * The occupancy of a slot is the average number of vehicles parked during it: two vehicles for half an hour
 * each count as one. A vehicle is parked from its entry to its exit; cancelled entries do not count.
 *
 * @param totalSpaces  spaces of the parking lot; percentages are over this number.
 * @param byHour       the 24 hours of the day, averaged over every day of the period.
 * @param byWeekday    Monday to Sunday.
 * @param days         every day of the period.
 * @param peakHours    up to three hours of the day with the highest average occupancy, highest first.
 * @param busiestDays  up to three days with the most entries, busiest first.
 * @param busiestWeekday weekday with the most entries on average; null when nothing came in.
 */
public record OccupancyReport(LocalDate from, LocalDate to, String timeZone, Instant generatedAt, int totalSpaces,
                              List<HourOccupancy> byHour, List<WeekdayActivity> byWeekday, List<DayOccupancy> days,
                              List<Integer> peakHours, List<LocalDate> busiestDays, DayOfWeek busiestWeekday) {

    private static final Duration SLOT = Duration.ofHours(1);
    private static final int RANKING_SIZE = 3;

    /**
     * @param entries         vehicles that came in during this hour, over the whole period.
     * @param averageVehicles vehicles parked on average during this hour, with two decimals.
     * @param averageOccupancy {@code averageVehicles} as a percentage of the spaces, with one decimal.
     */
    public record HourOccupancy(int hour, int entries, double averageVehicles, double averageOccupancy) {
    }

    /**
     * @param days           days of this weekday in the period, up to today.
     * @param averageEntries entries per day of this weekday, with one decimal.
     */
    public record WeekdayActivity(DayOfWeek dayOfWeek, int days, int entries, double averageEntries,
                                  double averageOccupancy) {
    }

    /**
     * @param peakVehicles most vehicles parked at the same time during the day.
     * @param peakHour     hour of the day with the highest average occupancy; null when the lot was empty.
     */
    public record DayOccupancy(LocalDate date, int entries, double averageOccupancy, int peakVehicles,
                               Integer peakHour) {
    }

    /** One hour of the period. {@code vehicleSeconds / seconds} is its average occupancy. */
    private static final class Slot {
        final Instant start;
        final long seconds;
        final LocalDate date;
        final int hour;
        long vehicleSeconds;

        Slot(Instant start, Instant end, ReportPeriod period) {
            ZonedDateTime local = start.atZone(period.zone());
            this.start = start;
            this.seconds = Duration.between(start, end).toSeconds();
            this.date = local.toLocalDate();
            this.hour = local.getHour();
        }

        double averageVehicles() {
            return seconds == 0 ? 0 : (double) vehicleSeconds / seconds;
        }
    }

    /** A vehicle parked inside the period, clipped to it. */
    private record Stay(Instant start, Instant end) {
    }

    /**
     * @param entries entries whose stay overlaps the period, whatever their status.
     * @param now     time of the report: vehicles still inside count up to it, and later hours are left out.
     */
    public static OccupancyReport of(ReportPeriod period, List<VehicleEntry> entries, int totalSpaces, Instant now) {
        Instant start = period.start();
        Instant end = now.isBefore(period.end()) ? now : period.end();
        LocalDate today = period.dateOf(now);

        List<VehicleEntry> served = entries.stream()
                .filter(entry -> entry.getStatus() != EntryStatus.CANCELLED)
                .toList();
        List<VehicleEntry> arrivals = served.stream()
                .filter(entry -> !entry.getEntryTime().isBefore(start) && entry.getEntryTime().isBefore(period.end()))
                .toList();
        List<Stay> stays = served.stream()
                .map(entry -> {
                    Instant exit = entry.getExitTime() == null ? now : entry.getExitTime();
                    Instant stayStart = entry.getEntryTime().isAfter(start) ? entry.getEntryTime() : start;
                    Instant stayEnd = exit.isBefore(end) ? exit : end;
                    return new Stay(stayStart, stayEnd);
                })
                .filter(stay -> stay.end().isAfter(stay.start()))
                .toList();

        List<Slot> slots = slots(period, start, end);
        for (Stay stay : stays) {
            addToSlots(stay, slots, start);
        }

        List<HourOccupancy> byHour = IntStream.range(0, 24)
                .mapToObj(hour -> {
                    double vehicles = average(slots, slot -> slot.hour == hour);
                    int count = (int) arrivals.stream().filter(entry -> hourOf(entry, period) == hour).count();
                    return new HourOccupancy(hour, count, round(vehicles, 2), percentage(vehicles, totalSpaces));
                })
                .toList();

        List<LocalDate> pastDays = period.days().stream().filter(day -> !day.isAfter(today)).toList();
        List<WeekdayActivity> byWeekday = Arrays.stream(DayOfWeek.values())
                .map(weekday -> {
                    int days = (int) pastDays.stream().filter(day -> day.getDayOfWeek() == weekday).count();
                    int count = (int) arrivals.stream()
                            .filter(entry -> period.dateOf(entry.getEntryTime()).getDayOfWeek() == weekday)
                            .count();
                    double vehicles = average(slots, slot -> slot.date.getDayOfWeek() == weekday);
                    return new WeekdayActivity(weekday, days, count, days == 0 ? 0 : round((double) count / days, 1),
                            percentage(vehicles, totalSpaces));
                })
                .toList();

        List<int[]> peaks = peakVehiclesByDay(period, stays);
        List<DayOccupancy> days = new ArrayList<>();
        List<LocalDate> periodDays = period.days();
        for (int i = 0; i < periodDays.size(); i++) {
            LocalDate day = periodDays.get(i);
            List<Slot> ofDay = slots.stream().filter(slot -> slot.date.equals(day)).toList();
            Integer peakHour = ofDay.stream()
                    .filter(slot -> slot.vehicleSeconds > 0)
                    .max(Comparator.comparingDouble(Slot::averageVehicles)
                            .thenComparing(slot -> -slot.hour))
                    .map(slot -> slot.hour)
                    .orElse(null);
            int count = (int) arrivals.stream().filter(entry -> period.dateOf(entry.getEntryTime()).equals(day)).count();
            days.add(new DayOccupancy(day, count, percentage(average(ofDay, slot -> true), totalSpaces),
                    peaks.get(i)[0], peakHour));
        }

        List<Integer> peakHours = byHour.stream()
                .filter(hour -> hour.averageVehicles() > 0)
                .sorted(Comparator.comparingDouble(HourOccupancy::averageVehicles).reversed()
                        .thenComparingInt(HourOccupancy::hour))
                .limit(RANKING_SIZE)
                .map(HourOccupancy::hour)
                .toList();
        List<LocalDate> busiestDays = days.stream()
                .filter(day -> day.entries() > 0)
                .sorted(Comparator.comparingInt(DayOccupancy::entries).reversed()
                        .thenComparing(DayOccupancy::date))
                .limit(RANKING_SIZE)
                .map(DayOccupancy::date)
                .toList();
        DayOfWeek busiestWeekday = byWeekday.stream()
                .filter(weekday -> weekday.entries() > 0)
                .max(Comparator.comparingDouble(WeekdayActivity::averageEntries)
                        .thenComparing(weekday -> -weekday.dayOfWeek().getValue()))
                .map(WeekdayActivity::dayOfWeek)
                .orElse(null);

        return new OccupancyReport(period.from(), period.to(), period.zone().getId(), now, totalSpaces, byHour,
                byWeekday, List.copyOf(days), peakHours, busiestDays, busiestWeekday);
    }

    private static List<Slot> slots(ReportPeriod period, Instant start, Instant end) {
        List<Slot> slots = new ArrayList<>();
        for (Instant slotStart = start; slotStart.isBefore(end); slotStart = slotStart.plus(SLOT)) {
            Instant slotEnd = slotStart.plus(SLOT);
            slots.add(new Slot(slotStart, slotEnd.isBefore(end) ? slotEnd : end, period));
        }
        return slots;
    }

    private static void addToSlots(Stay stay, List<Slot> slots, Instant start) {
        int first = (int) (Duration.between(start, stay.start()).toSeconds() / SLOT.toSeconds());
        for (int i = first; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (!slot.start.isBefore(stay.end())) {
                break;
            }
            Instant slotEnd = slot.start.plusSeconds(slot.seconds);
            Instant from = stay.start().isAfter(slot.start) ? stay.start() : slot.start;
            Instant to = stay.end().isBefore(slotEnd) ? stay.end() : slotEnd;
            if (to.isAfter(from)) {
                slot.vehicleSeconds += Duration.between(from, to).toSeconds();
            }
        }
    }

    /**
     * Most vehicles parked at the same time on each day of the period, in order. A vehicle that leaves when
     * another comes in does not overlap with it; one that stays past midnight counts on both days.
     */
    private static List<int[]> peakVehiclesByDay(ReportPeriod period, List<Stay> stays) {
        record Event(Instant at, int order, int change) {
        }
        List<Event> events = new ArrayList<>();
        for (Stay stay : stays) {
            events.add(new Event(stay.start(), 2, +1));
            events.add(new Event(stay.end(), 0, -1));
        }
        List<LocalDate> days = period.days();
        for (LocalDate day : days) {
            events.add(new Event(day.atStartOfDay(period.zone()).toInstant(), 1, 0));
        }
        events.sort(Comparator.comparing(Event::at).thenComparingInt(Event::order));

        List<int[]> peaks = days.stream().map(day -> new int[1]).toList();
        int parked = 0;
        for (Event event : events) {
            parked += event.change();
            long index = ChronoUnit.DAYS.between(period.from(), period.dateOf(event.at()));
            if (index >= 0 && index < days.size() && event.change() >= 0) {
                int[] peak = peaks.get((int) index);
                peak[0] = Math.max(peak[0], parked);
            }
        }
        return peaks;
    }

    private static int hourOf(VehicleEntry entry, ReportPeriod period) {
        return entry.getEntryTime().atZone(period.zone()).getHour();
    }

    private static double average(List<Slot> slots, Predicate<Slot> condition) {
        return slots.stream().filter(condition).mapToDouble(Slot::averageVehicles).average().orElse(0);
    }

    private static double percentage(double vehicles, int totalSpaces) {
        return VehiclesReport.percentage(vehicles, totalSpaces);
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }
}
