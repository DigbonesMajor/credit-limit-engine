package com.limitguard.decision;

import java.util.List;

public record Evaluation(RejectionReason rejectionReason, List<LimitCheck> checks) {

    public Outcome outcome() {
        return approved() ? Outcome.APPROVED : Outcome.REJECTED;
    }

    public boolean approved() {
        return rejectionReason == null;
    }

    public List<Long> limitIds() {
        return checks.stream().map(check -> check.limit().id()).toList();
    }
}
