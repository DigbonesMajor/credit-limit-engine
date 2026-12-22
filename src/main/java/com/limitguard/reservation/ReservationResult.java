package com.limitguard.reservation;

import java.util.Optional;
import java.util.UUID;

import com.limitguard.decision.Evaluation;

record ReservationResult(UUID decisionId, Evaluation evaluation, Optional<Reservation> reservation) {
}
