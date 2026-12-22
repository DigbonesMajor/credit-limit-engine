package com.limitguard.decision;

import java.util.UUID;

import com.limitguard.limit.CreditLimit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DecisionRepository {

    private final JdbcClient jdbc;

    DecisionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID save(String clientId, CreditRequest request, Assessment assessment) {
        Evaluation evaluation = assessment.evaluation();
        RejectionReason reason = evaluation.rejectionReason();
        UUID decisionId = jdbc.sql("""
                        INSERT INTO decision (client_id, customer_id, amount, currency, outcome, reason_code)
                        VALUES (:clientId, :customerId, :amount, :currency, :outcome, :reasonCode)
                        RETURNING id
                        """)
                .param("clientId", clientId)
                .param("customerId", assessment.customer().id())
                .param("amount", request.amount())
                .param("currency", request.currency())
                .param("outcome", evaluation.outcome().name())
                .param("reasonCode", reason == null ? null : reason.name())
                .query(UUID.class)
                .single();
        evaluation.checks().forEach(check -> saveCheck(decisionId, check));
        return decisionId;
    }

    private void saveCheck(UUID decisionId, LimitCheck check) {
        CreditLimit limit = check.limit();
        jdbc.sql("""
                        INSERT INTO decision_check (decision_id, limit_id, limit_amount, reserved_before,
                                                    utilised_before, limit_seq, passed)
                        VALUES (:decisionId, :limitId, :limitAmount, :reserved, :utilised, :seq, :passed)
                        """)
                .param("decisionId", decisionId)
                .param("limitId", limit.id())
                .param("limitAmount", limit.limitAmount())
                .param("reserved", limit.reservedAmount())
                .param("utilised", limit.utilisedAmount())
                .param("seq", limit.seq())
                .param("passed", check.passed())
                .update();
    }
}
