package com.limitguard.idempotency;

public record IdempotentCall(String clientId, String key, String operation) {
}
