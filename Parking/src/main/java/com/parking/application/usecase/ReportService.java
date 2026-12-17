package com.parking.application.usecase;

import com.parking.application.port.in.GenerateReportUseCase;
import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.application.port.out.SpaceRepositoryPort;
import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.application.port.out.VehicleEntryRepositoryPort;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.report.IncomeReport;
import com.parking.domain.report.OccupancyReport;
import com.parking.domain.report.ReportPeriod;
import com.parking.domain.report.VehiclesReport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService implements GenerateReportUseCase {

    /** Entry ids per query when loading payments: keeps the IN list well below the database limits. */
    static final int PAYMENT_BATCH_SIZE = 1000;

    private final PaymentRepositoryPort paymentRepository;
    private final VehicleEntryRepositoryPort entryRepository;
    private final SpaceRepositoryPort spaceRepository;
    private final TariffRepositoryPort tariffRepository;
    private final Clock clock;

    @Override
    public IncomeReport incomeReport(LocalDate from, LocalDate to) {
        Instant now = clock.instant();
        ReportPeriod period = period(from, to, now);
        return IncomeReport.of(period, paymentRepository.findPaidBetween(period.start(), period.end()), now);
    }

    @Override
    public VehiclesReport vehiclesReport(LocalDate from, LocalDate to) {
        Instant now = clock.instant();
        ReportPeriod period = period(from, to, now);
        List<VehicleEntry> entries = entryRepository.findEnteredBetween(period.start(), period.end());

        List<Long> chargedIds = entries.stream()
                .filter(entry -> entry.getCharge() != null)
                .map(VehicleEntry::getId)
                .toList();
        Map<Long, List<Payment>> paymentsByEntry = new HashMap<>();
        for (int i = 0; i < chargedIds.size(); i += PAYMENT_BATCH_SIZE) {
            List<Long> batch = chargedIds.subList(i, Math.min(i + PAYMENT_BATCH_SIZE, chargedIds.size()));
            paymentRepository.findValidByEntryIds(batch).forEach(payment -> paymentsByEntry
                    .computeIfAbsent(payment.getEntry().getId(), id -> new ArrayList<>()).add(payment));
        }
        return VehiclesReport.of(period, entries, paymentsByEntry, now);
    }

    @Override
    public OccupancyReport occupancyReport(LocalDate from, LocalDate to) {
        Instant now = clock.instant();
        ReportPeriod period = period(from, to, now);
        List<VehicleEntry> stays = entryRepository.findParkedBetween(period.start(), period.end());
        return OccupancyReport.of(period, stays, spaceRepository.findAll().size(), now);
    }

    private ReportPeriod period(LocalDate from, LocalDate to, Instant now) {
        ZoneId zone = tariffRepository.load().settings().zone();
        return ReportPeriod.of(from, to, zone, now.atZone(zone).toLocalDate());
    }
}
