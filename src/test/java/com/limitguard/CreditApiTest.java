package com.limitguard;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@Transactional
public abstract class CreditApiTest {

    @Autowired
    protected MockMvcTester mvc;

    @Autowired
    protected JdbcClient jdbc;

    @BeforeEach
    void createPortfolio() {
        jdbc.sql("""
                WITH new_country AS (
                    INSERT INTO country (code, name) VALUES ('DE', 'Germany') RETURNING code
                ), new_group AS (
                    INSERT INTO customer_group (external_ref, name) VALUES ('G-1', 'Group') RETURNING id
                ), new_customer AS (
                    INSERT INTO customer (external_ref, group_id, country_code)
                    SELECT 'C-1', new_group.id, new_country.code FROM new_group, new_country
                    RETURNING id
                )
                INSERT INTO credit_limit (level, customer_id, group_id, country_code, currency, limit_amount)
                SELECT 'CUSTOMER'::limit_level, id, NULL::bigint, NULL, 'EUR', 100 FROM new_customer
                UNION ALL
                SELECT 'GROUP', NULL, id, NULL, 'EUR', 500 FROM new_group
                UNION ALL
                SELECT 'COUNTRY', NULL, NULL, code, 'EUR', 1000 FROM new_country
                """).update();
    }

    protected MvcTestResult reserve(String customerRef, String amount, String currency) {
        return post("/v1/reservations", customerRef, amount, currency);
    }

    protected MvcTestResult post(String uri, String customerRef, String amount, String currency) {
        return command(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerRef": "%s", "amount": %s, "currency": "%s"}
                        """.formatted(customerRef, amount, currency))
                .exchange();
    }

    protected MockMvcRequestBuilder command(String uri, Object... uriVariables) {
        return mvc.post()
                .uri(uri, uriVariables)
                .header("X-Client-Id", "test-client")
                .header("Idempotency-Key", UUID.randomUUID());
    }

    protected void deleteAllRows() {
        jdbc.sql("""
                TRUNCATE country, customer_group, customer, credit_limit, decision, decision_check, reservation,
                         idempotency_record
                """).update();
    }

    protected long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }
}
