package com.limitguard.limit;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CreditLimitRepository {

    private static final String FIND_BY_OWNERS = """
            SELECT id, level, currency, limit_amount, reserved_amount, utilised_amount, seq,
                   status = 'ACTIVE' AS active
            FROM credit_limit
            WHERE customer_id = :customerId
               OR group_id = :groupId
               OR country_code = :countryCode
            ORDER BY level, id
            """;

    private final JdbcClient jdbc;

    CreditLimitRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<CreditLimit> findByOwners(long customerId, Long groupId, String countryCode) {
        return queryByOwners(FIND_BY_OWNERS, customerId, groupId, countryCode);
    }

    public List<CreditLimit> lockByOwners(long customerId, Long groupId, String countryCode) {
        return queryByOwners(FIND_BY_OWNERS + " FOR NO KEY UPDATE", customerId, groupId, countryCode);
    }

    private List<CreditLimit> queryByOwners(String sql, long customerId, Long groupId, String countryCode) {
        return jdbc.sql(sql)
                .param("customerId", customerId)
                .param("groupId", groupId)
                .param("countryCode", countryCode)
                .query(CreditLimit.class)
                .list();
    }

    Optional<LimitDetails> findDetails(long id) {
        return jdbc.sql("""
                        SELECT l.id, l.level, c.external_ref AS customer_ref, g.external_ref AS group_ref,
                               l.country_code, l.currency, l.limit_amount, l.reserved_amount, l.utilised_amount,
                               greatest(l.limit_amount - l.reserved_amount - l.utilised_amount, 0) AS available_amount,
                               l.status
                        FROM credit_limit l
                        LEFT JOIN customer c ON c.id = l.customer_id
                        LEFT JOIN customer_group g ON g.id = l.group_id
                        WHERE l.id = :id
                        """)
                .param("id", id)
                .query(LimitDetails.class)
                .optional();
    }

    void changeAmount(long id, long amount) {
        jdbc.sql("""
                        UPDATE credit_limit
                        SET limit_amount = :amount,
                            seq = seq + 1
                        WHERE id = :id AND limit_amount <> :amount
                        """)
                .param("id", id)
                .param("amount", amount)
                .update();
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

    public void lockByDecision(UUID decisionId) {
        jdbc.sql("""
                        SELECT id
                        FROM credit_limit
                        WHERE id IN (SELECT limit_id FROM decision_check WHERE decision_id = :decisionId)
                        ORDER BY level, id
                        FOR NO KEY UPDATE
                        """)
                .param("decisionId", decisionId)
                .query(Long.class)
                .list();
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
