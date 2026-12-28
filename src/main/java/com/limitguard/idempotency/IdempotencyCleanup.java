package com.limitguard.idempotency;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class IdempotencyCleanup {

    private final IdempotencyRepository records;
    private final IdempotencyProperties properties;

    IdempotencyCleanup(IdempotencyRepository records, IdempotencyProperties properties) {
        this.records = records;
        this.properties = properties;
    }

    @Scheduled(
            initialDelayString = "${limitguard.idempotency.cleanup-interval}",
            fixedDelayString = "${limitguard.idempotency.cleanup-interval}")
    void deleteExpiredRecords() {
        records.deleteOlderThan(properties.retention());
    }
}
