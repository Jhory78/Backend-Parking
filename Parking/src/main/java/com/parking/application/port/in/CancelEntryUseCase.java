package com.parking.application.port.in;

import com.parking.domain.entity.VehicleEntry;

import java.time.Duration;

/**
 * Cancels an entry registered by mistake, for example a plate misread by the OCR: the entry ends without a
 * charge and its space is freed at once. Recorded in the audit log with the reason.
 */
public interface CancelEntryUseCase {

    /** How long an operator has to cancel an entry; administrators can cancel it at any time. */
    Duration OPERATOR_CANCELLATION_WINDOW = Duration.ofMinutes(15);

    /**
     * @throws com.parking.domain.exception.EntryNotFoundException             when the entry does not exist.
     * @throws com.parking.domain.exception.EntryNotActiveException            when the vehicle already left.
     * @throws com.parking.domain.exception.EntryCancellationExpiredException when an operator is too late.
     * @throws com.parking.domain.exception.EntryHasPaymentsException         when the vehicle already paid.
     */
    VehicleEntry cancelEntry(CancelEntryCommand command);
}
