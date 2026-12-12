package com.parking.application.port.in;

import com.parking.domain.shift.ShiftClosureDetail;
import com.parking.domain.shift.ShiftSummary;

/**
 * RF-53: an operator closes its shift. The active shift of an operator runs from its previous closing (or its
 * first movement, if it never closed one) to now, so no movement is left out and there is no "open shift" step.
 */
public interface CloseShiftUseCase {

    /** The active shift of the operator, up to now. Empty (no movements) when there is nothing to close. */
    ShiftSummary currentShift(Long operatorId);

    /**
     * Closes the active shift of the operator and keeps its totals.
     *
     * @throws com.parking.domain.exception.EmptyShiftException         when the shift has no movements.
     * @throws com.parking.domain.exception.ShiftAlreadyClosedException when it was closed at the same time.
     */
    ShiftClosureDetail closeShift(CloseShiftCommand command);
}
