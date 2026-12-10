package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.RegisterPaymentUseCase;
import com.parking.infrastructure.adapter.in.rest.dto.PaymentResponse;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterPaymentRequest;
import com.parking.infrastructure.adapter.in.rest.mapper.BillingRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payments (Sprint 4). Available to operators and administrators.
 */
@RestController
@RequestMapping(ApiRoutes.PAYMENTS)
@RequiredArgsConstructor
public class PaymentController {

    private final RegisterPaymentUseCase registerPaymentUseCase;
    private final BillingRestMapper mapper;

    /** RF-30: pays the charge calculated by {@code POST /entries/exit}. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse registerPayment(@Valid @RequestBody RegisterPaymentRequest request,
                                           @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(registerPaymentUseCase.registerPayment(mapper.toCommand(request, currentUserId)));
    }
}
