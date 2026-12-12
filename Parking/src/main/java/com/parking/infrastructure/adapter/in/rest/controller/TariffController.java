package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.ConfigureTariffUseCase;
import com.parking.application.port.in.FindTariffUseCase;
import com.parking.domain.entity.VehicleType;
import com.parking.infrastructure.adapter.in.rest.dto.HolidayRequest;
import com.parking.infrastructure.adapter.in.rest.dto.TariffResponse;
import com.parking.infrastructure.adapter.in.rest.dto.UpdateMinimumChargeRequest;
import com.parking.infrastructure.adapter.in.rest.dto.UpdateNightRangeRequest;
import com.parking.infrastructure.adapter.in.rest.dto.UpdateVehicleRatesRequest;
import com.parking.infrastructure.adapter.in.rest.mapper.BillingRestMapper;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * The tariff. Reading it is open to operators and administrators (RF-27); configuring it is only for
 * administrators (RF-35 to RF-39). Every change answers with the whole tariff as it is afterwards.
 */
@RestController
@RequestMapping(ApiRoutes.RATES)
@RequiredArgsConstructor
public class TariffController {

    private final FindTariffUseCase findTariffUseCase;
    private final ConfigureTariffUseCase configureTariffUseCase;
    private final BillingRestMapper mapper;

    /** RF-27: rates per vehicle type, night range, minimum charge and the rate that applies now. */
    @GetMapping
    public TariffResponse findTariff() {
        return mapper.toResponse(findTariffUseCase.findTariff());
    }

    /** RF-37: night range. */
    @PutMapping(ApiRoutes.RATES_NIGHT_RANGE)
    @PreAuthorize("hasRole('ADMIN')")
    public TariffResponse updateNightRange(@Valid @RequestBody UpdateNightRangeRequest request) {
        return mapper.toResponse(configureTariffUseCase.updateNightRange(
                LocalTime.parse(request.nightStart()), LocalTime.parse(request.nightEnd())));
    }

    /** RF-39: minimum charge. */
    @PutMapping(ApiRoutes.RATES_MINIMUM_CHARGE)
    @PreAuthorize("hasRole('ADMIN')")
    public TariffResponse updateMinimumCharge(@Valid @RequestBody UpdateMinimumChargeRequest request) {
        return mapper.toResponse(configureTariffUseCase.updateMinimumCharge(request.minimumCharge()));
    }

    /** RF-35 (CAR), RF-36 (MOTORCYCLE): standard, night and holiday hourly rates of a vehicle type. */
    @PutMapping(ApiRoutes.RATES_BY_VEHICLE_TYPE)
    @PreAuthorize("hasRole('ADMIN')")
    public TariffResponse updateVehicleRates(@PathVariable VehicleType vehicleType,
                                             @Valid @RequestBody UpdateVehicleRatesRequest request) {
        return mapper.toResponse(configureTariffUseCase.updateVehicleRates(
                vehicleType, request.standard(), request.night(), request.holiday()));
    }

    /** RF-38: a new holiday. */
    @PostMapping(ApiRoutes.RATES_HOLIDAYS)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public TariffResponse addHoliday(@Valid @RequestBody HolidayRequest request) {
        return mapper.toResponse(configureTariffUseCase.addHoliday(request.date(), request.name()));
    }

    /** RF-38: the date stops being a holiday. */
    @DeleteMapping(ApiRoutes.RATES_HOLIDAY_BY_DATE)
    @PreAuthorize("hasRole('ADMIN')")
    public TariffResponse removeHoliday(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return mapper.toResponse(configureTariffUseCase.removeHoliday(date));
    }
}
