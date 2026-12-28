package com.limitguard.reservation;

import java.time.Duration;

import com.limitguard.idempotency.IdempotencyProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ReservationConfiguration {

    ReservationConfiguration(ReservationProperties reservation, IdempotencyProperties idempotency) {
        Duration holdDuration = reservation.holdDuration();
        Duration retention = idempotency.retention();
        if (retention.compareTo(holdDuration) < 0) {
            throw new IllegalStateException(
                    "limitguard.idempotency.retention (%s) must not be shorter than limitguard.reservation.hold-duration (%s)"
                            .formatted(retention, holdDuration));
        }
    }
}
