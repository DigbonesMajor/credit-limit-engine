package com.limitguard.decision;

import java.util.List;

import com.limitguard.limit.CreditLimit;
import com.limitguard.limit.LimitLevel;

public record LimitCheckResult(long limitId, LimitLevel level, long limit, long exposure, boolean passed) {

    public static List<LimitCheckResult> from(Evaluation evaluation) {
        return evaluation.checks().stream().map(LimitCheckResult::from).toList();
    }

    private static LimitCheckResult from(LimitCheck check) {
        CreditLimit limit = check.limit();
        return new LimitCheckResult(
                limit.id(), limit.level(), limit.limitAmount(), limit.exposure(), check.passed());
    }
}
