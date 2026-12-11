package com.parking.application.port.in;

/**
 * @param reason     why the entry was a mistake; goes to the audit log.
 * @param operatorId account that cancels it.
 */
public record CancelEntryCommand(Long entryId, String reason, Long operatorId) {
}
