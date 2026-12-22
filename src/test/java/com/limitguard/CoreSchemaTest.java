package com.limitguard;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class CoreSchemaTest {

    @Autowired
    private JdbcClient jdbc;

    private long groupId;
    private long customerId;

    @BeforeEach
    void createCustomerInGroupAndCountry() {
        jdbc.sql("INSERT INTO country (code, name) VALUES ('DE', 'Germany')").update();
        groupId = jdbc.sql("INSERT INTO customer_group (external_ref, name) VALUES ('G-1', 'Group') RETURNING id")
                .query(Long.class)
                .single();
        customerId = jdbc.sql("""
                        INSERT INTO customer (external_ref, group_id, country_code)
                        VALUES ('C-1', :groupId, 'DE')
                        RETURNING id
                        """)
                .param("groupId", groupId)
                .query(Long.class)
                .single();
    }

    @Test
    void sortsLimitsInLockOrder() {
        insertLimit("COUNTRY", null, null, "DE");
        insertLimit("GROUP", null, groupId, null);
        insertLimit("CUSTOMER", customerId, null, null);

        List<String> levels = jdbc.sql("SELECT level::text FROM credit_limit ORDER BY credit_limit.level, id")
                .query(String.class)
                .list();

        assertThat(levels).containsExactly("CUSTOMER", "GROUP", "COUNTRY");
    }

    @Test
    void allowsOneLimitPerOwner() {
        insertLimit("CUSTOMER", customerId, null, null);

        assertViolates("credit_limit_customer_id_key", () -> insertLimit("CUSTOMER", customerId, null, null));
    }

    @Test
    void requiresExactlyOneLimitOwner() {
        assertViolates("credit_limit_single_owner", () -> insertLimit("CUSTOMER", customerId, groupId, null));
    }

    @Test
    void requiresLimitOwnerToMatchLevel() {
        assertViolates("credit_limit_owner_matches_level", () -> insertLimit("GROUP", customerId, null, null));
    }

    @Test
    void recordsExposureAboveLimitAfterCut() {
        insertLimit("CUSTOMER", customerId, null, null);
        jdbc.sql("UPDATE credit_limit SET utilised_amount = 80").update();

        jdbc.sql("UPDATE credit_limit SET limit_amount = 50").update();

        assertThat(jdbc.sql("SELECT utilised_amount - limit_amount FROM credit_limit").query(Long.class).single())
                .isEqualTo(30);
    }

    @ParameterizedTest
    @CsvSource({"APPROVED, INSUFFICIENT_HEADROOM", "REJECTED,"})
    void requiresReasonOnlyForRejections(String outcome, String reasonCode) {
        assertViolates("decision_reason_only_when_rejected", () -> insertDecision(outcome, reasonCode));
    }

    @Test
    void allowsOneReservationPerDecision() {
        UUID decisionId = insertDecision("APPROVED", null);
        insertReservation(decisionId);

        assertViolates("reservation_decision_id_key", () -> insertReservation(decisionId));
    }

    @ParameterizedTest
    @CsvSource({
            "CONFIRMED, 101, true, reservation_confirmed_within_held",
            "CONFIRMED, 0, true, reservation_confirmed_amount_matches_status",
            "RELEASED, 40, true, reservation_confirmed_amount_matches_status",
            "RELEASED, 0, false, reservation_closed_at_matches_status",
            "HELD, 0, true, reservation_closed_at_matches_status"
    })
    void rejectsContradictoryReservationState(String status, long confirmed, boolean closed, String constraint) {
        insertReservation(insertDecision("APPROVED", null));

        assertViolates(constraint, () -> jdbc.sql("""
                        UPDATE reservation
                        SET status = :status,
                            confirmed_amount = :confirmed,
                            closed_at = CASE WHEN :closed THEN now() END
                        """)
                .param("status", status)
                .param("confirmed", confirmed)
                .param("closed", closed)
                .update());
    }

    private void insertLimit(String level, Long customerId, Long groupId, String countryCode) {
        jdbc.sql("""
                        INSERT INTO credit_limit (level, customer_id, group_id, country_code, currency, limit_amount)
                        VALUES (:level::limit_level, :customerId, :groupId, :countryCode, 'EUR', 100)
                        """)
                .param("level", level)
                .param("customerId", customerId)
                .param("groupId", groupId)
                .param("countryCode", countryCode)
                .update();
    }

    private UUID insertDecision(String outcome, String reasonCode) {
        return jdbc.sql("""
                        INSERT INTO decision (client_id, customer_id, amount, currency, outcome, reason_code)
                        VALUES ('test-client', :customerId, 100, 'EUR', :outcome, :reasonCode)
                        RETURNING id
                        """)
                .param("customerId", customerId)
                .param("outcome", outcome)
                .param("reasonCode", reasonCode)
                .query(UUID.class)
                .single();
    }

    private void insertReservation(UUID decisionId) {
        jdbc.sql("""
                        INSERT INTO reservation (decision_id, customer_id, amount, currency, expires_at)
                        VALUES (:decisionId, :customerId, 100, 'EUR', now() + interval '15 minutes')
                        """)
                .param("decisionId", decisionId)
                .param("customerId", customerId)
                .update();
    }

    private static void assertViolates(String constraint, Runnable statement) {
        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(statement::run)
                .withMessageContaining(constraint);
    }
}
