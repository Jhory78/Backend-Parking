package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.FindPaymentsUseCase;
import com.parking.application.port.in.RegisterPaymentUseCase;
import com.parking.application.port.in.VoidPaymentUseCase;
import com.parking.infrastructure.adapter.in.rest.dto.PaymentResponse;
import com.parking.infrastructure.adapter.in.rest.dto.ReasonRequest;
import com.parking.infrastructure.adapter.in.rest.dto.ReceiptResponse;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterPaymentRequest;
import com.parking.infrastructure.adapter.in.rest.mapper.BillingRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Payments. Registering and reading them is open to operators and administrators; voiding one is only for
 * administrators (RF-32).
 */
@RestController
@RequestMapping(ApiRoutes.PAYMENTS)
@RequiredArgsConstructor
public class PaymentController {

    private final RegisterPaymentUseCase registerPaymentUseCase;
    private final VoidPaymentUseCase voidPaymentUseCase;
    private final FindPaymentsUseCase findPaymentsUseCase;
    private final BillingRestMapper mapper;

    /** RF-30, RF-34: pays the charge calculated by {@code POST /entries/exit} and frees the space. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse registerPayment(@Valid @RequestBody RegisterPaymentRequest request,
                                           @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(registerPaymentUseCase.registerPayment(mapper.toCommand(request, currentUserId)));
    }

    /** A payment, voided or not. */
    @GetMapping(ApiRoutes.PAYMENT_BY_ID)
    public PaymentResponse findPayment(@PathVariable Long paymentId) {
        return mapper.toResponse(findPaymentsUseCase.findPayment(paymentId));
    }

    /** RF-31: the receipt of a payment. */
    @GetMapping(ApiRoutes.PAYMENT_RECEIPT)
    public ReceiptResponse findReceipt(@PathVariable Long paymentId) {
        return mapper.toReceipt(findPaymentsUseCase.findPayment(paymentId));
    }

    /** RF-32, RF-33: voids a payment; the entry can then be paid again. */
    @PostMapping(ApiRoutes.PAYMENT_VOID)
    @PreAuthorize("hasRole('ADMIN')")
    public PaymentResponse voidPayment(@PathVariable Long paymentId, @Valid @RequestBody ReasonRequest request,
                                       @AuthenticationPrincipal(expression = "id") Long currentUserId) {
        return mapper.toResponse(voidPaymentUseCase.voidPayment(mapper.toCommand(paymentId, request, currentUserId)));
    }
}
