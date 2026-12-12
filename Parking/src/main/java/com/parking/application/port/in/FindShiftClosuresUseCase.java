package com.parking.application.port.in;

import com.parking.domain.shift.ShiftClosureDetail;
import com.parking.domain.shift.ShiftClosurePage;

/** RF-53: closings handed in. An administrator sees every closing; an operator, only its own. */
public interface FindShiftClosuresUseCase {

    int MAX_PAGE_SIZE = 100;

    /**
     * @param operatorId only the closings of this operator; null for all. Ignored for operators.
     */
    ShiftClosurePage findClosures(Long requesterId, Long operatorId, int page, int size);

    /**
     * @throws com.parking.domain.exception.ShiftClosureNotFoundException when it does not exist, or it belongs
     *         to another operator and the requester is not an administrator.
     */
    ShiftClosureDetail findClosure(Long requesterId, Long closureId);
}
