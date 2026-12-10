package com.parking.domain.entity;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @param entries           most recent entry first.
 * @param page              zero-based.
 * @param paymentsByEntryId payments of the entries of this page, by entry id; unpaid entries are absent.
 */
public record EntryHistoryPage(List<VehicleEntry> entries, int page, int size, long totalElements, int totalPages,
                               Map<Long, Payment> paymentsByEntryId) {

    public EntryHistoryPage {
        entries = List.copyOf(entries);
        paymentsByEntryId = Map.copyOf(paymentsByEntryId);
    }

    /** A page whose payments are not loaded yet. */
    public EntryHistoryPage(List<VehicleEntry> entries, int page, int size, long totalElements, int totalPages) {
        this(entries, page, size, totalElements, totalPages, Map.of());
    }

    public EntryHistoryPage withPayments(Collection<Payment> payments) {
        Map<Long, Payment> byEntryId = payments.stream()
                .collect(Collectors.toMap(payment -> payment.getEntry().getId(), Function.identity()));
        return new EntryHistoryPage(entries, page, size, totalElements, totalPages, byEntryId);
    }

    /** The payment of {@code entry}, or null when it was not paid. */
    public Payment paymentOf(VehicleEntry entry) {
        return paymentsByEntryId.get(entry.getId());
    }
}
