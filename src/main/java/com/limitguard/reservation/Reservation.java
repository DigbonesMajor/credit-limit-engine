package com.limitguard.reservation;

import java.time.OffsetDateTime;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Reservation(
        UUID id,
        UUID decisionId,
        String customerRef,
        long amount,
        long confirmedAmount,
        String currency,
        ReservationStatus status,
        OffsetDateTime expiresAt,
        OffsetDateTime closedAt) {
}
