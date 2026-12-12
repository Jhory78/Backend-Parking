package com.parking.infrastructure.adapter.in.rest.mapper;

import com.parking.domain.entity.ShiftClosure;
import com.parking.domain.shift.ShiftClosureDetail;
import com.parking.domain.shift.ShiftClosurePage;
import com.parking.domain.shift.ShiftSummary;
import com.parking.infrastructure.adapter.in.rest.dto.EntryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.ShiftClosurePageResponse;
import com.parking.infrastructure.adapter.in.rest.dto.ShiftClosureResponse;
import org.springframework.stereotype.Component;

@Component
public class ShiftRestMapper {

    public ShiftClosureResponse toResponse(ShiftClosureDetail detail) {
        return toResponse(detail.closure(), detail.summary());
    }

    public ShiftClosurePageResponse toResponse(ShiftClosurePage page) {
        return new ShiftClosurePageResponse(
                page.closures().stream().map(closure -> toResponse(closure, null)).toList(),
                page.page(), page.size(), page.totalElements(), page.totalPages());
    }

    private static ShiftClosureResponse toResponse(ShiftClosure closure, ShiftSummary detail) {
        return new ShiftClosureResponse(
                closure.getId(),
                new EntryResponse.Operator(closure.getOperator().getId(), closure.getOperator().getName()),
                closure.getStartedAt(),
                closure.getClosedAt(),
                closure.getEntries(),
                closure.getExits(),
                closure.getCancelledEntries(),
                closure.getPayments(),
                closure.getTotalAmount(),
                closure.getCashAmount(),
                closure.getCardAmount(),
                closure.getTransferAmount(),
                closure.getVoidedPayments(),
                closure.getVoidedAmount(),
                closure.getCashCounted(),
                closure.cashDifference(),
                closure.getNotes(),
                detail);
    }
}
