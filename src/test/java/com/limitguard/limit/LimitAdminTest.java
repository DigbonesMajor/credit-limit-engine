package com.limitguard.limit;

import java.util.UUID;

import com.limitguard.CreditApiTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import static org.assertj.core.api.Assertions.assertThat;

class LimitAdminTest extends CreditApiTest {

    @ParameterizedTest
    @CsvSource({"CUSTOMER, customerRef, C-1", "GROUP, groupRef, G-1", "COUNTRY, countryCode, DE"})
    void showsWhoTheLimitBelongsTo(String level, String ownerField, String owner) {
        assertThat(getLimit(limitId(level)))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$." + ownerField)
                .isEqualTo(owner);
    }

    @Test
    void showsReservedUtilisedAndAvailable() {
        confirm(reserve(30));
        reserve(20);

        assertThat(getLimit(limitId("CUSTOMER"))).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "level": "CUSTOMER",
                  "currency": "EUR",
                  "limitAmount": 100,
                  "reservedAmount": 20,
                  "utilisedAmount": 30,
                  "availableAmount": 50,
                  "status": "ACTIVE"
                }
                """);
    }

    @Test
    void raisedLimitAppliesToTheNextRequest() {
        assertThat(reserve("C-1", "150", "EUR")).bodyJson().extractingPath("$.outcome").isEqualTo("REJECTED");

        assertThat(changeLimit("CUSTOMER", "150")).hasStatusOk();

        assertThat(reserve("C-1", "150", "EUR")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void reservationCanStillBeConfirmedAfterCut() {
        UUID reservationId = reserve(60);

        assertThat(changeLimit("CUSTOMER", "10")).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"limitAmount": 10, "reservedAmount": 60, "availableAmount": 0}
                """);

        assertThat(reserve("C-1", "1", "EUR")).bodyJson().extractingPath("$.outcome").isEqualTo("REJECTED");
        assertThat(confirm(reservationId)).hasStatusOk();
        assertThat(getLimit(limitId("CUSTOMER"))).bodyJson().isLenientlyEqualTo("""
                {"limitAmount": 10, "reservedAmount": 0, "utilisedAmount": 60, "availableAmount": 0}
                """);
    }

    @Test
    void repeatedChangeIsRecordedOnce() {
        changeLimit("CUSTOMER", "150");
        changeLimit("CUSTOMER", "150");

        assertThat(jdbc.sql("SELECT seq FROM credit_limit WHERE level = 'CUSTOMER'").query(Long.class).single())
                .isEqualTo(1);
    }

    @Test
    void acceptsZeroLimit() {
        assertThat(changeLimit("CUSTOMER", "0")).hasStatusOk();
        assertThat(reserve("C-1", "1", "EUR")).bodyJson().extractingPath("$.outcome").isEqualTo("REJECTED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "null"})
    void refusesInvalidAmount(String amount) {
        assertThat(changeLimit("CUSTOMER", amount)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void returnsNotFoundForUnknownLimit() {
        assertThat(getLimit(-1)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(changeLimit(-1, "10")).hasStatus(HttpStatus.NOT_FOUND);
    }

    private UUID reserve(long amount) {
        assertThat(reserve("C-1", String.valueOf(amount), "EUR")).hasStatus(HttpStatus.CREATED);
        return jdbc.sql("SELECT id FROM reservation ORDER BY id DESC LIMIT 1").query(UUID.class).single();
    }

    private MvcTestResult confirm(UUID reservationId) {
        return mvc.post().uri("/v1/reservations/{id}/confirm", reservationId).exchange();
    }

    private MvcTestResult getLimit(long id) {
        return mvc.get().uri("/v1/limits/{id}", id).exchange();
    }

    private MvcTestResult changeLimit(String level, String amount) {
        return changeLimit(limitId(level), amount);
    }

    private MvcTestResult changeLimit(long id, String amount) {
        return mvc.put()
                .uri("/v1/limits/{id}/amount", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %s}".formatted(amount))
                .exchange();
    }

    private long limitId(String level) {
        return jdbc.sql("SELECT id FROM credit_limit WHERE level = :level::limit_level")
                .param("level", level)
                .query(Long.class)
                .single();
    }
}
