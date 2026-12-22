package com.limitguard.limit;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CreditLimitRepository {

    private final JdbcClient jdbc;

    CreditLimitRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<CreditLimit> findByOwners(long customerId, Long groupId, String countryCode) {
        return jdbc.sql("""
                        SELECT id, level, currency, limit_amount, reserved_amount, utilised_amount, seq,
                               status = 'ACTIVE' AS active
                        FROM credit_limit
                        WHERE customer_id = :customerId
                           OR group_id = :groupId
                           OR country_code = :countryCode
                        ORDER BY level, id
                        """)
                .param("customerId", customerId)
                .param("groupId", groupId)
                .param("countryCode", countryCode)
                .query(CreditLimit.class)
                .list();
    }

    public void reserve(Collection<Long> limitIds, long amount) {
        jdbc.sql("""
                        UPDATE credit_limit
                        SET reserved_amount = reserved_amount + :amount,
                            seq = seq + 1
                        WHERE id IN (:limitIds)
                        """)
                .param("amount", amount)
                .param("limitIds", limitIds)
                .update();
    }

    public void settle(UUID decisionId, long heldAmount, long confirmedAmount) {
        jdbc.sql("""
                        UPDATE credit_limit
                        SET reserved_amount = reserved_amount - :heldAmount,
                            utilised_amount = utilised_amount + :confirmedAmount,
                            seq = seq + 1
                        WHERE id IN (SELECT limit_id FROM decision_check WHERE decision_id = :decisionId)
                        """)
                .param("heldAmount", heldAmount)
                .param("confirmedAmount", confirmedAmount)
                .param("decisionId", decisionId)
                .update();
    }
}
