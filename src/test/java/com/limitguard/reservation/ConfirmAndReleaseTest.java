package com.limitguard.reservation;

import java.util.UUID;

import com.limitguard.CreditApiTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;

class ConfirmAndReleaseTest extends CreditApiTest {

    private UUID reservationId;

    @BeforeEach
    void reserveSixty() {
        assertThat(reserve("C-1", "60", "EUR")).hasStatus(HttpStatus.CREATED);
        reservationId = jdbc.sql("SELECT id FROM reservation").query(UUID.class).single();
    }

    @Test
    void confirmMovesHeldCreditToUtilised() {
        assertThat(confirm()).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"status": "CONFIRMED", "amount": 60, "confirmedAmount": 60}
                """);
        assertEveryLimitHas(0, 60);
    }

    @Test
    void partialConfirmReleasesTheRest() {
        assertThat(confirm(45)).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"status": "CONFIRMED", "amount": 60, "confirmedAmount": 45}
                """);
        assertEveryLimitHas(0, 45);
    }

    @Test
    void releaseReturnsHeldCredit() {
        assertThat(release()).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("RELEASED");
        assertEveryLimitHas(0, 0);
    }

    @Test
    void confirmsAfterLimitIsCutBelowTheHold() {
        jdbc.sql("UPDATE credit_limit SET limit_amount = 10").update();

        assertThat(confirm()).hasStatusOk();
        assertEveryLimitHas(0, 60);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "GROUP", "COUNTRY"})
    void confirmsAgainstLimitThatBecameInactive(String level) {
        deactivate(level);

        assertThat(confirm()).hasStatusOk();
        assertEveryLimitHas(0, 60);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "GROUP", "COUNTRY"})
    void releasesAgainstLimitThatBecameInactive(String level) {
        deactivate(level);

        assertThat(release()).hasStatusOk();
        assertEveryLimitHas(0, 0);
    }

    @Test
    void returnsCreditToTheGroupItWasTakenFrom() {
        jdbc.sql("""
                WITH new_group AS (
                    INSERT INTO customer_group (external_ref, name) VALUES ('G-2', 'Other') RETURNING id
                ), moved AS (
                    UPDATE customer SET group_id = new_group.id FROM new_group
                )
                INSERT INTO credit_limit (level, group_id, currency, limit_amount, reserved_amount)
                SELECT 'GROUP', id, 'EUR', 500, 200 FROM new_group
                """).update();

        assertThat(release()).hasStatusOk();

        assertThat(jdbc.sql("""
                        SELECT l.reserved_amount
                        FROM credit_limit l JOIN customer_group g ON g.id = l.group_id
                        ORDER BY g.external_ref
                        """).query(Long.class).list())
                .containsExactly(0L, 200L);
    }

    @Test
    void refusesToConfirmMoreThanHeld() {
        assertThat(confirm(61)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertEveryLimitHas(60, 0);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void refusesNonPositiveConfirmation(long amount) {
        assertThat(confirm(amount)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertEveryLimitHas(60, 0);
    }

    @Test
    void repeatedConfirmChangesNothing() {
        confirm(45);

        assertThat(confirm(45)).hasStatusOk();
        assertEveryLimitHas(0, 45);
    }

    @Test
    void repeatedReleaseChangesNothing() {
        release();

        assertThat(release()).hasStatusOk();
        assertEveryLimitHas(0, 0);
    }

    @Test
    void refusesToConfirmDifferentAmountAfterConfirmation() {
        confirm(45);

        assertThat(confirm(50)).hasStatus(HttpStatus.CONFLICT);
        assertEveryLimitHas(0, 45);
    }

    @Test
    void refusesToReleaseAfterConfirmation() {
        confirm();

        assertThat(release()).hasStatus(HttpStatus.CONFLICT);
        assertEveryLimitHas(0, 60);
    }

    @Test
    void refusesToConfirmAfterRelease() {
        release();

        assertThat(confirm()).hasStatus(HttpStatus.CONFLICT);
        assertEveryLimitHas(0, 0);
    }

    @Test
    void refusesToConfirmOverdueReservation() {
        makeOverdue();

        assertThat(confirm()).hasStatus(HttpStatus.CONFLICT);
        assertEveryLimitHas(60, 0);
    }

    @Test
    void releasesOverdueReservation() {
        makeOverdue();

        assertThat(release()).hasStatusOk();
        assertEveryLimitHas(0, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"confirm", "release"})
    void returnsNotFoundForUnknownReservation(String action) {
        assertThat(mvc.post().uri("/v1/reservations/{id}/{action}", UUID.randomUUID(), action))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    private MvcTestResult confirm() {
        return mvc.post().uri("/v1/reservations/{id}/confirm", reservationId).exchange();
    }

    private MvcTestResult confirm(long amount) {
        return mvc.post()
                .uri("/v1/reservations/{id}/confirm", reservationId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %d}".formatted(amount))
                .exchange();
    }

    private MvcTestResult release() {
        return mvc.post().uri("/v1/reservations/{id}/release", reservationId).exchange();
    }

    private void deactivate(String level) {
        jdbc.sql("UPDATE credit_limit SET status = 'INACTIVE' WHERE level = :level::limit_level")
                .param("level", level)
                .update();
    }

    private void makeOverdue() {
        jdbc.sql("UPDATE reservation SET expires_at = now() - interval '1 second'").update();
    }

    private void assertEveryLimitHas(long reserved, long utilised) {
        assertThat(jdbc.sql("SELECT reserved_amount FROM credit_limit").query(Long.class).list())
                .hasSize(3)
                .containsOnly(reserved);
        assertThat(jdbc.sql("SELECT utilised_amount FROM credit_limit").query(Long.class).list())
                .containsOnly(utilised);
    }
}
