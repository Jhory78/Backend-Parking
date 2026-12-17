package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.PaymentKind;
import com.parking.domain.entity.PaymentMethod;
import com.parking.domain.entity.VehicleType;

import java.time.Instant;

/**
 * RF-31: payment receipt, with everything about the service. Amounts in whole Colombian pesos.
 *
 * @param number        printed on the receipt, e.g. {@code RC-000042}.
 * @param space         code of the space the vehicle used.
 * @param exitTime      null while the vehicle is inside: since RF-56 it pays before leaving.
 * @param kind          RF-56: the stay, or extra time after the grace time.
 * @param chargedFrom   start of the time this payment covers: the entry, or the previous payment.
 * @param chargedUntil  end of the time this payment covers: the payment, or the exit before RF-56.
 * @param voided        a voided payment still has its receipt, marked as voided.
 */
public record ReceiptResponse(
        String number,
        Long paymentId,
        Long entryId,
        String plate,
        VehicleType vehicleType,
        String space,
        Instant entryTime,
        Instant exitTime,
        Long durationMinutes,
        PaymentKind kind,
        Instant chargedFrom,
        Instant chargedUntil,
        EntryResponse.ChargeSummary charge,
        PaymentMethod method,
        Instant paidAt,
        EntryResponse.Operator registeredBy,
        boolean voided,
        Instant voidedAt,
        String voidReason
) {
}
