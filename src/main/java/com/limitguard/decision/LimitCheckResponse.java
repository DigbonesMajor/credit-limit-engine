package com.limitguard.decision;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
record LimitCheckResponse(
        Outcome outcome,
        RejectionReason reason,
        long amount,
        String currency,
        List<LimitCheckResult> checks) {

    static LimitCheckResponse of(CreditRequest request, Evaluation evaluation) {
        return new LimitCheckResponse(
                evaluation.outcome(),
                evaluation.rejectionReason(),
                request.amount(),
                request.currency(),
                LimitCheckResult.from(evaluation));
    }
}
