package com.limitguard.reservation;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("limitguard.reservation")
record ReservationProperties(Duration holdDuration) {
}
