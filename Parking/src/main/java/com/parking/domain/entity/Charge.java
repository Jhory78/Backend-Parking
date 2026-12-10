package com.parking.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * What a stay costs, calculated at the exit (RF-27, RF-28). Amounts in whole Colombian pesos.
 *
 * @param rateType       which hourly rate was applied.
 * @param hourlyRate     price of each hour or fraction.
 * @param billedHours    hours charged: every started hour counts as a whole one.
 * @param minimumApplied true when {@code hourlyRate × billedHours} was below the minimum charge.
 * @param amount         what has to be paid.
 */
@Embeddable
public record Charge(

        @Enumerated(EnumType.STRING)
        @Column(name = "rate_type", length = 20)
        RateType rateType,

        @Column(name = "hourly_rate")
        Long hourlyRate,

        @Column(name = "billed_hours")
        Integer billedHours,

        @Column(name = "minimum_applied")
        Boolean minimumApplied,

        @Column(name = "amount_due")
        Long amount
) {
}
