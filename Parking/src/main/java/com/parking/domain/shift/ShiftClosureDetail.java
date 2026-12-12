package com.parking.domain.shift;

import com.parking.domain.entity.ShiftClosure;

/**
 * A closing with the detail of its shift (RF-53). The totals of {@code closure} were frozen when it was closed;
 * {@code summary} is read again, so a payment voided afterwards shows as voided there.
 *
 * @param timeZone of the parking lot, to show local times.
 */
public record ShiftClosureDetail(ShiftClosure closure, ShiftSummary summary, String timeZone) {
}
