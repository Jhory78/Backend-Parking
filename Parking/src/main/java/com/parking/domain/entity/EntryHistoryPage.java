package com.parking.domain.entity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @param entries           most recent entry first.
 * @param page              zero-based.
 * @param paymentsByEntryId valid payments of the entries of this page, by entry id; unpaid entries are absent.
 *                          Since RF-56 an entry can have several: its stay and extra time.
 */
public record EntryHistoryPage(List<VehicleEntry> entries, int page, int size, long totalElements, int totalPages,
                               Map<Long, List<Payment>> paymentsByEntryId) {

    public EntryHistoryPage {
        entries = List.copyOf(entries);
        paymentsByEntryId = Map.copyOf(paymentsByEntryId);
    }

    /** A page whose payments are not loaded yet. */
    public EntryHistoryPage(List<VehicleEntry> entries, int page, int size, long totalElements, int totalPages) {
        this(entries, page, size, totalElements, totalPages, Map.of());
    }

    public EntryHistoryPage withPayments(Collection<Payment> payments) {
        Map<Long, List<Payment>> byEntryId = payments.stream()
                .collect(Collectors.groupingBy(payment -> payment.getEntry().getId()));
        return new EntryHistoryPage(entries, page, size, totalElements, totalPages, byEntryId);
    }

    /** The valid payments of {@code entry}; empty when it was not paid. */
    public List<Payment> paymentsOf(VehicleEntry entry) {
        return paymentsByEntryId.getOrDefault(entry.getId(), List.of());
    }
}
