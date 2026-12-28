package com.limitguard.reservation;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.limitguard.CreditApiTest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BusyLimitTest extends CreditApiTest {

    @Autowired
    private HikariDataSource dataSource;

    @AfterEach
    void removePortfolio() {
        jdbc.sql("TRUNCATE country, customer_group, customer, credit_limit, decision, decision_check, reservation")
                .update();
    }

    @Test
    void asksCallerToRetryWhenLimitStaysLocked() throws SQLException {
        try (Connection holder = lockCountryLimit()) {
            assertThat(reserve("C-1", "10", "EUR"))
                    .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                    .hasHeader("Retry-After", "1");
            holder.rollback();
        }

        assertThat(count("decision")).isZero();
        assertThat(reserve("C-1", "10", "EUR")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void retriesUntilLimitIsUnlocked() throws SQLException {
        try (Connection holder = lockCountryLimit()) {
            CompletableFuture<Void> unlock = CompletableFuture.runAsync(
                    () -> rollback(holder), CompletableFuture.delayedExecutor(1500, TimeUnit.MILLISECONDS));

            assertThat(reserve("C-1", "10", "EUR")).hasStatus(HttpStatus.CREATED);
            unlock.join();
        }

        assertThat(count("decision")).isEqualTo(1);
    }

    @Test
    void asksCallerToRetryWhenNoConnectionIsFree() throws SQLException {
        List<Connection> held = new ArrayList<>();
        try {
            for (int i = 0; i < dataSource.getMaximumPoolSize(); i++) {
                held.add(dataSource.getConnection());
            }

            assertThat(reserve("C-1", "10", "EUR"))
                    .hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                    .hasHeader("Retry-After", "1");
        } finally {
            for (Connection connection : held) {
                connection.close();
            }
        }
    }

    private Connection lockCountryLimit() throws SQLException {
        Connection connection = dataSource.getConnection();
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("SELECT id FROM credit_limit WHERE level = 'COUNTRY' FOR UPDATE");
        }
        return connection;
    }

    private static void rollback(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
