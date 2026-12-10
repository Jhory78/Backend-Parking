package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.FindTariffUseCase;
import com.parking.infrastructure.adapter.in.rest.dto.TariffResponse;
import com.parking.infrastructure.adapter.in.rest.mapper.BillingRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tariff in force (Sprint 4). Available to operators and administrators.
 */
@RestController
@RequestMapping(ApiRoutes.RATES)
@RequiredArgsConstructor
public class TariffController {

    private final FindTariffUseCase findTariffUseCase;
    private final BillingRestMapper mapper;

    /** RF-27: rates per vehicle type, night range, minimum charge and the rate that applies now. */
    @GetMapping
    public TariffResponse findTariff() {
        return mapper.toResponse(findTariffUseCase.findTariff());
    }
}
