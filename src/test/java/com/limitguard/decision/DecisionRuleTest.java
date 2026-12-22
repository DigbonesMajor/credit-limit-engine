package com.limitguard.decision;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.limitguard.limit.CreditLimit;
import com.limitguard.limit.LimitLevel;
import org.junit.jupiter.api.Test;

import static com.limitguard.limit.LimitLevel.COUNTRY;
import static com.limitguard.limit.LimitLevel.CUSTOMER;
import static com.limitguard.limit.LimitLevel.GROUP;
import static org.assertj.core.api.Assertions.assertThat;

class DecisionRuleTest {

    private static final Set<LimitLevel> ALL_LEVELS = EnumSet.allOf(LimitLevel.class);

    @Test
    void approvesAmountThatExactlyFillsEveryLimit() {
        Evaluation evaluation = DecisionRule.evaluate(
                40, ALL_LEVELS, List.of(limit(CUSTOMER, 100, 60), limit(GROUP, 100, 60), limit(COUNTRY, 100, 60)));

        assertThat(evaluation.outcome()).isEqualTo(Outcome.APPROVED);
        assertThat(evaluation.checks()).allMatch(LimitCheck::passed);
    }

    @Test
    void rejectsAmountOneUnitAboveHeadroom() {
        Evaluation evaluation = DecisionRule.evaluate(
                41, ALL_LEVELS, List.of(limit(CUSTOMER, 100, 60), limit(GROUP, 500, 60), limit(COUNTRY, 500, 60)));

        assertThat(evaluation.rejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_HEADROOM);
    }

    @Test
    void reportsEveryLevelWhenOneFails() {
        Evaluation evaluation = DecisionRule.evaluate(
                50, ALL_LEVELS, List.of(limit(CUSTOMER, 40, 0), limit(GROUP, 100, 0), limit(COUNTRY, 40, 0)));

        assertThat(evaluation.checks()).extracting(LimitCheck::passed).containsExactly(false, true, false);
    }

    @Test
    void rejectsWhenRequiredLimitIsMissing() {
        Evaluation evaluation = DecisionRule.evaluate(
                10, ALL_LEVELS, List.of(limit(CUSTOMER, 100, 0), limit(COUNTRY, 100, 0)));

        assertThat(evaluation.rejectionReason()).isEqualTo(RejectionReason.LIMIT_NOT_FOUND);
    }

    @Test
    void approvesCustomerWithoutGroup() {
        Evaluation evaluation = DecisionRule.evaluate(
                10, EnumSet.of(CUSTOMER, COUNTRY), List.of(limit(CUSTOMER, 100, 0), limit(COUNTRY, 100, 0)));

        assertThat(evaluation.approved()).isTrue();
    }

    @Test
    void rejectsWhenLimitIsInactive() {
        CreditLimit inactive = new CreditLimit(1, GROUP, "EUR", 100, 0, 0, 0, false);

        Evaluation evaluation = DecisionRule.evaluate(
                10, ALL_LEVELS, List.of(limit(CUSTOMER, 100, 0), inactive, limit(COUNTRY, 100, 0)));

        assertThat(evaluation.rejectionReason()).isEqualTo(RejectionReason.LIMIT_INACTIVE);
    }

    @Test
    void rejectsWhenLimitIsAlreadyBreached() {
        Evaluation evaluation = DecisionRule.evaluate(
                1, EnumSet.of(CUSTOMER, COUNTRY), List.of(limit(CUSTOMER, 50, 80), limit(COUNTRY, 100, 0)));

        assertThat(evaluation.rejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_HEADROOM);
    }

    private static CreditLimit limit(LimitLevel level, long limitAmount, long utilised) {
        return new CreditLimit(level.ordinal(), level, "EUR", limitAmount, 0, utilised, 0, true);
    }
}
