package com.limitguard.reservation;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.limitguard.decision.CreditRequest;
import com.limitguard.decision.Evaluation;
import com.limitguard.decision.LimitCheckResult;
import com.limitguard.decision.Outcome;
import com.limitguard.decision.RejectionReason;

@JsonInclude(JsonInclude.Include.NON_NULL)
record ReservationResponse(
        UUID decisionId,
        Outcome outcome,
        RejectionReason reason,
        UUID reservationId,
        OffsetDateTime expiresAt,
        long amount,
        String currency,
        List<LimitCheckResult> checks) {

    static ReservationResponse of(CreditRequest request, ReservationResult result) {
        Evaluation evaluation = result.evaluation();
        return new ReservationResponse(
                result.decisionId(),
                evaluation.outcome(),
                evaluation.rejectionReason(),
                result.reservation().map(Reservation::id).orElse(null),
                result.reservation().map(Reservation::expiresAt).orElse(null),
                request.amount(),
                request.currency(),
                LimitCheckResult.from(evaluation));
    }
}
