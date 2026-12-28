package com.limitguard.idempotency;

import java.time.Duration;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class IdempotencyRepository {

    private final JdbcClient jdbc;

    IdempotencyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // The no-op update makes a duplicate wait for the first request and then return its committed row.
    IdempotencyRecord claim(IdempotentCall call, byte[] requestHash) {
        return jdbc.sql("""
                        INSERT INTO idempotency_record (client_id, idempotency_key, operation, request_hash)
                        VALUES (:clientId, :key, :operation, :requestHash)
                        ON CONFLICT (client_id, idempotency_key)
                            DO UPDATE SET idempotency_key = excluded.idempotency_key
                        RETURNING operation, request_hash, response_status, response_location, response_body
                        """)
                .param("clientId", call.clientId())
                .param("key", call.key())
                .param("operation", call.operation())
                .param("requestHash", requestHash)
                .query(IdempotencyRecord.class)
                .single();
    }

    void saveResponse(IdempotentCall call, int status, String location, String body) {
        jdbc.sql("""
                        UPDATE idempotency_record
                        SET response_status = :status,
                            response_location = :location,
                            response_body = :body
                        WHERE client_id = :clientId AND idempotency_key = :key
                        """)
                .param("status", status)
                .param("location", location)
                .param("body", body)
                .param("clientId", call.clientId())
                .param("key", call.key())
                .update();
    }

    int deleteOlderThan(Duration retention) {
        return jdbc.sql("""
                        DELETE FROM idempotency_record
                        WHERE created_at < now() - make_interval(secs => :retentionSeconds)
                        """)
                .param("retentionSeconds", retention.toSeconds())
                .update();
    }
}
