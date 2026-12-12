package com.parking.domain.report;

import com.parking.domain.entity.Payment;
import com.parking.domain.entity.PaymentMethod;
import com.parking.domain.entity.VehicleType;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * RF-48: money received in a period, by day and vehicle type. A payment counts on the day it was paid;
 * voided payments are left out of every total and reported apart.
 *
 * @param days every day of the period, also those without payments.
 */
public record IncomeReport(LocalDate from, LocalDate to, String timeZone, Instant generatedAt,
                           Total total, List<VehicleTypeIncome> byVehicleType,
                           List<PaymentMethodIncome> byPaymentMethod, List<DayIncome> days, Total voided) {

    /** Amounts in whole Colombian pesos. */
    public record Total(long amount, int payments) {

        static Total of(List<Payment> payments) {
            return new Total(payments.stream().mapToLong(Payment::getAmount).sum(), payments.size());
        }
    }

    public record VehicleTypeIncome(VehicleType vehicleType, long amount, int payments) {
    }

    public record PaymentMethodIncome(PaymentMethod method, long amount, int payments) {
    }

    public record DayIncome(LocalDate date, long amount, int payments, List<VehicleTypeIncome> byVehicleType) {
    }

    /**
     * @param payments payments with {@code paidAt} inside the period, voided ones included.
     */
    public static IncomeReport of(ReportPeriod period, List<Payment> payments, Instant generatedAt) {
        List<Payment> valid = payments.stream().filter(payment -> !payment.isVoided()).toList();
        List<Payment> voided = payments.stream().filter(Payment::isVoided).toList();

        List<DayIncome> days = period.days().stream()
                .map(day -> {
                    List<Payment> ofDay = filter(valid, payment -> period.dateOf(payment.getPaidAt()).equals(day));
                    Total total = Total.of(ofDay);
                    return new DayIncome(day, total.amount(), total.payments(), byVehicleType(ofDay));
                })
                .toList();
        List<PaymentMethodIncome> byMethod = Arrays.stream(PaymentMethod.values())
                .map(method -> {
                    Total total = Total.of(filter(valid, payment -> payment.getMethod() == method));
                    return new PaymentMethodIncome(method, total.amount(), total.payments());
                })
                .toList();

        return new IncomeReport(period.from(), period.to(), period.zone().getId(), generatedAt, Total.of(valid),
                byVehicleType(valid), byMethod, days, Total.of(voided));
    }

    private static List<VehicleTypeIncome> byVehicleType(List<Payment> payments) {
        return Arrays.stream(VehicleType.values())
                .map(type -> {
                    Total total = Total.of(filter(payments, payment -> payment.getEntry().getVehicleType() == type));
                    return new VehicleTypeIncome(type, total.amount(), total.payments());
                })
                .toList();
    }

    private static List<Payment> filter(List<Payment> payments, Predicate<Payment> condition) {
        return payments.stream().filter(condition).toList();
    }
}
