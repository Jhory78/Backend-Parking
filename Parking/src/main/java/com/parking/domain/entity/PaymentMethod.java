package com.parking.domain.entity;

/**
 * How a charge was paid (RF-30). Nequi, Daviplata and bank transfers are {@link #TRANSFER}.
 */
public enum PaymentMethod {
    CASH,
    CARD,
    TRANSFER
}
