package com.limitguard.idempotency;

import java.io.UnsupportedEncodingException;
import java.util.UUID;

import com.limitguard.CreditApiTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class IdempotentRequestTest extends CreditApiTest {

    private static final String RESERVE_60 = """
            {"customerRef": "C-1", "amount": 60, "currency": "EUR"}
            """;

    @Autowired
    private IdempotencyCleanup cleanup;

    @AfterEach
    void removePortfolio() {
        deleteAllRows();
    }

    @Test
    void retryReturnsTheOriginalApproval() throws UnsupportedEncodingException {
        MvcTestResult first = reserve("key-1", RESERVE_60);
        MvcTestResult retry = reserve("key-1", RESERVE_60);

        assertThat(first).hasStatus(HttpStatus.CREATED);
        assertSameResponse(retry, first);
        assertThat(count("decision")).isEqualTo(1);
        assertThat(count("reservation")).isEqualTo(1);
    }

    @Test
    void retryReturnsTheOriginalRejectionAfterLimitIsRaised() throws UnsupportedEncodingException {
        String tooMuch = """
                {"customerRef": "C-1", "amount": 150, "currency": "EUR"}
                """;
        MvcTestResult first = reserve("key-1", tooMuch);
        jdbc.sql("UPDATE credit_limit SET limit_amount = 1000").update();

        assertSameResponse(reserve("key-1", tooMuch), first);
        assertThat(count("reservation")).isZero();
    }

    @Test
    void retriedConfirmReturnsTheOriginalAnswer() throws UnsupportedEncodingException {
        String path = "/v1/reservations/" + heldReservation() + "/confirm";
        MvcTestResult first = send("client-1", "key-2", path, "{\"amount\": 45}");

        assertThat(first).hasStatusOk();
        assertSameResponse(send("client-1", "key-2", path, "{\"amount\": 45}"), first);
    }

    @Test
    void formattingDoesNotMakeARequestDifferent() throws UnsupportedEncodingException {
        MvcTestResult first = reserve("key-1", RESERVE_60);

        assertSameResponse(reserve("key-1", "{\"currency\":\"EUR\",\"amount\":60,\"customerRef\":\"C-1\"}"), first);
    }

    @Test
    void refusesSameKeyWithDifferentBody() {
        reserve("key-1", RESERVE_60);

        assertThat(reserve("key-1", """
                        {"customerRef": "C-1", "amount": 10, "currency": "EUR"}
                        """))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(count("decision")).isEqualTo(1);
    }

    @Test
    void refusesSameKeyWithDifferentOperation() {
        UUID reservationId = heldReservation();
        String reservation = "/v1/reservations/" + reservationId;
        assertThat(send("client-1", "key-2", reservation + "/confirm", "")).hasStatusOk();

        assertThat(send("client-1", "key-2", reservation + "/release", ""))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(jdbc.sql("SELECT status FROM reservation").query(String.class).single()).isEqualTo("CONFIRMED");
    }

    @Test
    void refusesSameKeyForAnotherReservation() {
        send("client-1", "key-2", "/v1/reservations/" + heldReservation() + "/release", "");

        assertThat(send("client-1", "key-2", "/v1/reservations/" + UUID.randomUUID() + "/release", ""))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void keysBelongToOneClient() {
        assertThat(send("client-1", "key-1", "/v1/reservations", RESERVE_60)).hasStatus(HttpStatus.CREATED);
        assertThat(send("client-2", "key-1", "/v1/reservations", RESERVE_60))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.outcome")
                .isEqualTo("REJECTED");
        assertThat(count("decision")).isEqualTo(2);
    }

    @Test
    void failedRequestDoesNotUseUpTheKey() {
        assertThat(reserve("key-1", """
                        {"customerRef": "C-404", "amount": 60, "currency": "EUR"}
                        """))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(count("idempotency_record")).isZero();

        assertThat(reserve("key-1", RESERVE_60)).hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/v1/reservations", "/v1/reservations/00000000-0000-0000-0000-000000000000/release"})
    void refusesMissingKey(String path) {
        assertThat(mvc.post()
                        .uri(path)
                        .header("X-Client-Id", "client-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(RESERVE_60))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void refusesBlankOrOverlongKey() {
        assertThat(reserve("  ", RESERVE_60)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(reserve("k".repeat(256), RESERVE_60)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(count("decision")).isZero();
    }

    @Test
    void deletesKeysOlderThanADay() {
        reserve("old", RESERVE_60);
        jdbc.sql("UPDATE idempotency_record SET created_at = now() - interval '24 hours 1 second'").update();
        reserve("recent", RESERVE_60);
        jdbc.sql("""
                UPDATE idempotency_record
                SET created_at = now() - interval '23 hours 59 minutes'
                WHERE idempotency_key = 'recent'
                """).update();

        cleanup.deleteExpiredRecords();

        assertThat(jdbc.sql("SELECT idempotency_key FROM idempotency_record").query(String.class).list())
                .containsExactly("recent");
    }

    private UUID heldReservation() {
        assertThat(reserve("key-1", RESERVE_60)).hasStatus(HttpStatus.CREATED);
        return jdbc.sql("SELECT id FROM reservation").query(UUID.class).single();
    }

    private MvcTestResult reserve(String key, String body) {
        return send("client-1", key, "/v1/reservations", body);
    }

    private MvcTestResult send(String clientId, String key, String path, String body) {
        return mvc.post()
                .uri(path)
                .header("X-Client-Id", clientId)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private static void assertSameResponse(MvcTestResult actual, MvcTestResult expected)
            throws UnsupportedEncodingException {
        assertThat(actual.getResponse().getStatus()).isEqualTo(expected.getResponse().getStatus());
        assertThat(actual.getResponse().getHeader("Location")).isEqualTo(expected.getResponse().getHeader("Location"));
        assertThat(actual.getResponse().getContentAsString()).isEqualTo(expected.getResponse().getContentAsString());
    }
}
