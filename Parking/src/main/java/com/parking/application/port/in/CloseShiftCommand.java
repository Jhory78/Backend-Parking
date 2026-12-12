package com.parking.application.port.in;

/**
 * @param cashCounted cash the operator counted and hands in; null when not declared.
 * @param notes       optional remarks for the administration.
 */
public record CloseShiftCommand(Long operatorId, Long cashCounted, String notes) {
}
