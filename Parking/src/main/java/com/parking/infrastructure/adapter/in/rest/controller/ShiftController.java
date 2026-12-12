package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.CloseShiftCommand;
import com.parking.application.port.in.CloseShiftUseCase;
import com.parking.application.port.in.FindShiftClosuresUseCase;
import com.parking.domain.shift.ShiftSummary;
import com.parking.infrastructure.adapter.in.rest.dto.CloseShiftRequest;
import com.parking.infrastructure.adapter.in.rest.dto.ShiftClosurePageResponse;
import com.parking.infrastructure.adapter.in.rest.dto.ShiftClosureResponse;
import com.parking.infrastructure.adapter.in.rest.export.ReportDocuments;
import com.parking.infrastructure.adapter.in.rest.export.ReportFileResponder;
import com.parking.infrastructure.adapter.in.rest.mapper.ShiftRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shift closing (RF-53, Sprint 5). Every user closes its own shift; an administrator also sees every closing
 * handed in, and an operator only its own.
 */
@RestController
@RequestMapping(ApiRoutes.SHIFTS)
@RequiredArgsConstructor
public class ShiftController {

    private final CloseShiftUseCase closeShiftUseCase;
    private final FindShiftClosuresUseCase findShiftClosuresUseCase;
    private final ShiftRestMapper mapper;
    private final ReportDocuments documents;
    private final ReportFileResponder files;

    /** The active shift of the current user, up to now: what would be closed. */
    @GetMapping(ApiRoutes.SHIFTS_CURRENT)
    public ShiftSummary currentShift(@AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return closeShiftUseCase.currentShift(currentUserId);
    }

    /** Closes the active shift of the current user. 409 when it has no movements. */
    @PostMapping(ApiRoutes.SHIFTS_CURRENT_CLOSE)
    @ResponseStatus(HttpStatus.CREATED)
    public ShiftClosureResponse closeShift(@Valid @RequestBody(required = false) CloseShiftRequest request,
                                           @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        CloseShiftRequest body = request == null ? new CloseShiftRequest(null, null) : request;
        return mapper.toResponse(closeShiftUseCase.closeShift(
                new CloseShiftCommand(currentUserId, body.cashCounted(), body.notes())));
    }

    /** Most recent first. {@code operatorId} filters (administrators only; operators always get their own). */
    @GetMapping(ApiRoutes.SHIFT_CLOSURES)
    public ShiftClosurePageResponse findClosures(@RequestParam(required = false) Long operatorId,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size,
                                                 @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(findShiftClosuresUseCase.findClosures(currentUserId, operatorId, page, size));
    }

    @GetMapping(ApiRoutes.SHIFT_CLOSURE_BY_ID)
    public ShiftClosureResponse findClosure(@PathVariable Long closureId,
                                            @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(findShiftClosuresUseCase.findClosure(currentUserId, closureId));
    }

    /** The closing as a PDF or Excel file, to hand in to the administration. */
    @GetMapping(ApiRoutes.SHIFT_CLOSURE_EXPORT)
    public ResponseEntity<byte[]> exportClosure(@PathVariable Long closureId,
                                                @RequestParam(required = false) String format,
                                                @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return files.respond(format,
                () -> documents.shiftClosure(findShiftClosuresUseCase.findClosure(currentUserId, closureId)));
    }
}
