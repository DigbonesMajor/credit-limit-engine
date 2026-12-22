package com.limitguard.decision;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.limitguard.limit.CreditLimit;
import com.limitguard.limit.LimitLevel;

final class DecisionRule {

    private DecisionRule() {
    }

    static Evaluation evaluate(long amount, Set<LimitLevel> requiredLevels, List<CreditLimit> limits) {
        List<LimitCheck> checks = limits.stream()
                .map(limit -> new LimitCheck(limit, limit.canAccommodate(amount)))
                .toList();
        return new Evaluation(rejectionReason(requiredLevels, checks), checks);
    }

    private static RejectionReason rejectionReason(Set<LimitLevel> requiredLevels, List<LimitCheck> checks) {
        Set<LimitLevel> presentLevels = checks.stream()
                .map(check -> check.limit().level())
                .collect(Collectors.toSet());
        if (!presentLevels.containsAll(requiredLevels)) {
            return RejectionReason.LIMIT_NOT_FOUND;
        }
        if (checks.stream().anyMatch(check -> !check.limit().active())) {
            return RejectionReason.LIMIT_INACTIVE;
        }
        if (checks.stream().anyMatch(check -> !check.passed())) {
            return RejectionReason.INSUFFICIENT_HEADROOM;
        }
        return null;
    }
}
