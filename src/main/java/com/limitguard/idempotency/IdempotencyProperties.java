package com.limitguard.idempotency;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("limitguard.idempotency")
public record IdempotencyProperties(Duration retention) {
}
