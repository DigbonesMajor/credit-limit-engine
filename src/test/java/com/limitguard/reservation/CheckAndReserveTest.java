package com.limitguard.reservation;

import com.limitguard.CreditApiTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;

class CheckAndReserveTest extends CreditApiTest {

    private static final String VALID_REQUEST = """
            {"customerRef": "C-1", "amount": 10, "currency": "EUR"}
            """;

    @Test
    void checkReportsEveryLimitAndHoldsNothing() {
        MvcTestResult result = post("/v1/limit-checks", "C-1", "60", "EUR");

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "outcome": "APPROVED",
                  "checks": [
                    {"level": "CUSTOMER", "limit": 100, "exposure": 0, "passed": true},
                    {"level": "GROUP", "limit": 500, "exposure": 0, "passed": true},
                    {"level": "COUNTRY", "limit": 1000, "exposure": 0, "passed": true}
                  ]
                }
                """);
        assertThat(totalReserved()).isZero();
        assertThat(count("decision")).isZero();
    }

    @Test
    void approvedRequestHoldsCreditOnEveryLimit() {
        MvcTestResult result = reserve("C-1", "60", "EUR");

        assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.outcome").isEqualTo("APPROVED");
        assertThat(jdbc.sql("SELECT reserved_amount FROM credit_limit").query(Long.class).list())
                .containsExactly(60L, 60L, 60L);
        assertThat(jdbc.sql("SELECT seq FROM credit_limit").query(Long.class).list()).containsOnly(1L);
        assertThat(count("decision_check")).isEqualTo(3);

        String location = result.getResponse().getHeader("Location");
        assertThat(mvc.get().uri(location)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"customerRef": "C-1", "amount": 60, "confirmedAmount": 0, "currency": "EUR", "status": "HELD"}
                """);
    }

    @Test
    void holdExpiresAfterConfiguredDuration() {
        reserve("C-1", "60", "EUR");

        assertThat(jdbc.sql("""
                        SELECT r.expires_at - d.decided_at BETWEEN interval '15 minutes' AND interval '16 minutes'
                        FROM reservation r JOIN decision d ON d.id = r.decision_id
                        """).query(Boolean.class).single()).isTrue();
    }

    @Test
    void countsEarlierReservationsAgainstTheLimit() {
        reserve("C-1", "60", "EUR");

        assertRejected(reserve("C-1", "41", "EUR"), "INSUFFICIENT_HEADROOM");
        assertThat(reserve("C-1", "40", "EUR")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void rejectedDecisionIsStoredWithoutReservation() {
        assertRejected(reserve("C-1", "101", "EUR"), "INSUFFICIENT_HEADROOM");

        assertThat(count("decision")).isEqualTo(1);
        assertThat(count("decision_check")).isEqualTo(3);
        assertThat(count("reservation")).isZero();
        assertThat(totalReserved()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "GROUP", "COUNTRY"})
    void inactiveLimitRejectsNewRequests(String level) {
        jdbc.sql("UPDATE credit_limit SET status = 'INACTIVE' WHERE level = :level::limit_level")
                .param("level", level)
                .update();

        assertRejected(reserve("C-1", "10", "EUR"), "LIMIT_INACTIVE");
        assertThat(count("reservation")).isZero();
        assertThat(totalReserved()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "GROUP", "COUNTRY"})
    void missingLimitRejectsNewRequests(String level) {
        jdbc.sql("DELETE FROM credit_limit WHERE level = :level::limit_level").param("level", level).update();

        assertRejected(reserve("C-1", "10", "EUR"), "LIMIT_NOT_FOUND");
        assertThat(count("reservation")).isZero();
    }

    @Test
    void customerWithoutGroupNeedsOnlyCustomerAndCountryLimits() {
        jdbc.sql("UPDATE customer SET group_id = NULL").update();

        assertThat(reserve("C-1", "10", "EUR")).hasStatus(HttpStatus.CREATED);
        assertThat(count("decision_check")).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "null"})
    void refusesInvalidAmount(String amount) {
        assertThat(reserve("C-1", amount, "EUR"))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .extractingPath("$.errors.amount")
                .isNotNull();
        assertThat(count("decision")).isZero();
    }

    @Test
    void refusesFractionalAmountInsteadOfRounding() {
        assertThat(reserve("C-1", "10.5", "EUR")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USD", "eur"})
    void refusesUnsupportedCurrency(String currency) {
        assertThat(reserve("C-1", "10", currency)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(count("decision")).isZero();
    }

    @Test
    void refusesUnknownCustomer() {
        assertThat(reserve("C-404", "10", "EUR")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void refusesBlankClientId(String clientId) {
        assertThat(mvc.post()
                        .uri("/v1/reservations")
                        .header("X-Client-Id", clientId)
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(count("decision")).isZero();
    }

    @Test
    void refusesMissingClientId() {
        assertThat(mvc.post()
                        .uri("/v1/reservations")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(count("decision")).isZero();
    }

    @Test
    void returnsNotFoundForUnknownReservation() {
        assertThat(mvc.get().uri("/v1/reservations/00000000-0000-0000-0000-000000000000"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    private static void assertRejected(MvcTestResult result, String reason) {
        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"outcome": "REJECTED", "reason": "%s"}
                """.formatted(reason));
    }

    private long totalReserved() {
        return jdbc.sql("SELECT coalesce(sum(reserved_amount), 0) FROM credit_limit").query(Long.class).single();
    }
}
