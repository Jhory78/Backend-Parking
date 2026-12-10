package com.parking.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Price of one hour (or fraction) for a vehicle type, in whole Colombian pesos (RF-27).
 */
@Entity
@Table(name = "rates")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Rate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "vehicle_type", nullable = false, length = 20)
    private VehicleType vehicleType;

    @Enumerated(EnumType.STRING)
    @Column(name = "rate_type", nullable = false, length = 20)
    private RateType rateType;

    @Column(name = "hourly_rate", nullable = false)
    private long hourlyRate;

    public static Rate of(VehicleType vehicleType, RateType rateType, long hourlyRate) {
        if (hourlyRate < 0) {
            throw new IllegalArgumentException("A rate cannot be negative");
        }
        Rate rate = new Rate();
        rate.vehicleType = vehicleType;
        rate.rateType = rateType;
        rate.hourlyRate = hourlyRate;
        return rate;
    }
}
