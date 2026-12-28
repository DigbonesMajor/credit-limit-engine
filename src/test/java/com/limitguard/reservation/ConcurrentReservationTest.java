package com.limitguard.reservation;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import com.limitguard.LimitGuardApplication;
import com.limitguard.PostgresTestConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConcurrentReservationTest {

    private static final int CUSTOMERS = 4;
    private static final int REQUESTS = 64;

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PostgreSQLContainer postgres;

    @LocalServerPort
    private int port;

    private ConfigurableApplicationContext secondInstance;
    private List<Integer> ports;

    @BeforeAll
    void startSecondInstance() {
        secondInstance = new SpringApplicationBuilder(LimitGuardApplication.class)
                .run(
                        "--server.port=0",
                        "--spring.datasource.url=" + postgres.getJdbcUrl(),
                        "--spring.datasource.username=" + postgres.getUsername(),
                        "--spring.datasource.password=" + postgres.getPassword());
        ports = List.of(port, secondInstance.getEnvironment().getRequiredProperty("local.server.port", Integer.class));
    }

    @AfterAll
    void stopSecondInstance() {
        secondInstance.close();
    }

    @BeforeEach
    void createPortfolio() {
        jdbc.sql("TRUNCATE country, customer_group, customer, credit_limit, decision, decision_check, reservation, "
                        + "idempotency_record")
                .update();
        jdbc.sql("INSERT INTO country (code, name) VALUES ('DE', 'Germany')").update();
        jdbc.sql("INSERT INTO customer_group (external_ref, name) VALUES ('G-1', 'Group')").update();
        jdbc.sql("""
                        INSERT INTO customer (external_ref, group_id, country_code)
                        SELECT 'C-' || n, g.id, 'DE' FROM customer_group g, generate_series(0, :last) n
                        """)
                .param("last", CUSTOMERS - 1)
                .update();
        jdbc.sql("""
                INSERT INTO credit_limit (level, country_code, currency, limit_amount)
                VALUES ('COUNTRY', 'DE', 'EUR', 100000)
                """).update();
        jdbc.sql("""
                INSERT INTO credit_limit (level, group_id, currency, limit_amount)
                SELECT 'GROUP', id, 'EUR', 100000 FROM customer_group
                """).update();
        jdbc.sql("""
                INSERT INTO credit_limit (level, customer_id, currency, limit_amount)
                SELECT 'CUSTOMER', id, 'EUR', 100000 FROM customer
                """).update();
    }

    @RepeatedTest(5)
    void neverOverspendsOneCustomerLimit() throws Exception {
        setLimit("CUSTOMER", 100);

        List<Integer> statuses = inParallel(REQUESTS, i -> reserve(i, "C-0", 10));

        assertThat(statuses).containsOnly(200, 201);
        assertThat(statuses).filteredOn(status -> status == 201).hasSize(10);
        assertBalancesMatchReservations();
    }

    @RepeatedTest(5)
    void neverOverspendsCountryLimitSharedByCustomers() throws Exception {
        setLimit("COUNTRY", 100);

        List<Integer> statuses = inParallel(REQUESTS, i -> reserve(i, "C-" + i % CUSTOMERS, 10));

        assertThat(statuses).containsOnly(200, 201);
        assertThat(statuses).filteredOn(status -> status == 201).hasSize(10);
        assertBalancesMatchReservations();
    }

    @RepeatedTest(5)
    void mixedOperationsKeepBalancesConsistent() throws Exception {
        inParallel(REQUESTS, i -> reserve(i, "C-" + i % CUSTOMERS, 10));
        List<UUID> held = jdbc.sql("SELECT id FROM reservation ORDER BY id").query(UUID.class).list();

        List<Integer> statuses = inParallel(REQUESTS * 2, i -> switch (i % 4) {
            case 0, 1 -> close(i, held.get(i / 4), "confirm");
            case 2 -> close(i, held.get(REQUESTS - 1 - i / 4), "release");
            default -> reserve(i, "C-" + i / 4 % CUSTOMERS, 10);
        });

        assertThat(statuses).containsOnly(200, 201, 409);
        assertBalancesMatchReservations();
    }

    @RepeatedTest(5)
    void identicalSimultaneousRequestsCreateOneReservation() throws Exception {
        List<HttpResponse<String>> responses = inParallel(8, i -> post(i % 2, "key-1", "/v1/reservations", """
                {"customerRef": "C-0", "amount": 10, "currency": "EUR"}
                """));

        assertThat(responses).extracting(HttpResponse::statusCode).containsOnly(201);
        assertThat(responses).extracting(HttpResponse::body).containsOnly(responses.getFirst().body());
        assertThat(responses)
                .extracting(response -> response.headers().firstValue("Location").orElseThrow())
                .containsOnly(responses.getFirst().headers().firstValue("Location").orElseThrow());
        assertThat(jdbc.sql("SELECT count(*) FROM reservation").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM decision").query(Long.class).single()).isEqualTo(1);
        assertBalancesMatchReservations();
    }

    private void setLimit(String level, long amount) {
        jdbc.sql("UPDATE credit_limit SET limit_amount = :amount WHERE level = :level::limit_level")
                .param("amount", amount)
                .param("level", level)
                .update();
    }

    private int reserve(int request, String customerRef, long amount) throws IOException, InterruptedException {
        return post(request, "/v1/reservations", """
                {"customerRef": "%s", "amount": %d, "currency": "EUR"}
                """.formatted(customerRef, amount));
    }

    private int close(int request, UUID reservationId, String action) throws IOException, InterruptedException {
        return post(request, "/v1/reservations/" + reservationId + "/" + action, "");
    }

    private int post(int request, String path, String body) throws IOException, InterruptedException {
        int instance = request / 4 % ports.size();
        return post(instance, UUID.randomUUID().toString(), path, body).statusCode();
    }

    private HttpResponse<String> post(int instance, String key, String path, String body)
            throws IOException, InterruptedException {
        HttpRequest httpRequest = HttpRequest.newBuilder(URI.create("http://localhost:" + ports.get(instance) + path))
                .header("X-Client-Id", "test-client")
                .header("Idempotency-Key", key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(httpRequest, HttpResponse.BodyHandlers.ofString());
    }

    private static <T> List<T> inParallel(int count, Request<T> request) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<T>> futures = IntStream.range(0, count)
                    .mapToObj(i -> executor.submit((Callable<T>) () -> {
                        start.await();
                        return request.send(i);
                    }))
                    .toList();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }

    private void assertBalancesMatchReservations() {
        assertThat(jdbc.sql("""
                        SELECT count(*)
                        FROM credit_limit l
                        LEFT JOIN LATERAL (
                            SELECT coalesce(sum(r.amount) FILTER (WHERE r.status = 'HELD'), 0) AS held,
                                   coalesce(sum(r.confirmed_amount), 0) AS confirmed
                            FROM decision_check c
                            JOIN reservation r USING (decision_id)
                            WHERE c.limit_id = l.id
                        ) expected ON true
                        WHERE l.reserved_amount <> expected.held
                           OR l.utilised_amount <> expected.confirmed
                           OR l.reserved_amount + l.utilised_amount > l.limit_amount
                        """).query(Long.class).single())
                .as("limits that are overspent or disagree with their reservations")
                .isZero();
    }

    @FunctionalInterface
    private interface Request<T> {
        T send(int index) throws Exception;
    }
}
