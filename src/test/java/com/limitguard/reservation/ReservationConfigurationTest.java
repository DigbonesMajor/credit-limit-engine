package com.limitguard.reservation;

import com.limitguard.idempotency.IdempotencyProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationConfigurationTest {

    private final ApplicationContextRunner application = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class)
            .withPropertyValues("limitguard.reservation.hold-duration=15m");

    @Test
    void refusesToStartWhenKeysExpireBeforeReservations() {
        application.withPropertyValues("limitguard.idempotency.retention=899s").run(context -> assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining("limitguard.idempotency.retention")
                .hasMessageContaining("limitguard.reservation.hold-duration"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"15m", "24h"})
    void startsWhenKeysOutliveReservations(String retention) {
        application.withPropertyValues("limitguard.idempotency.retention=" + retention)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({ReservationProperties.class, IdempotencyProperties.class})
    @Import(ReservationConfiguration.class)
    static class TestConfiguration {
    }
}
