package com.limitguard.idempotency;

import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Supplier;

import com.limitguard.persistence.LockingTransaction;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs a request and saves its response in one transaction, so a retry with the same key gets the same answer.
 * A request that fails with an exception saves nothing, and its key can be used again.
 */
@Component
public class IdempotentExecutor {

    private final IdempotencyRepository records;
    private final JsonMapper json;

    IdempotentExecutor(IdempotencyRepository records, JsonMapper json) {
        this.records = records;
        this.json = json;
    }

    @LockingTransaction
    public ResponseEntity<String> execute(
            IdempotentCall call, Object requestBody, Supplier<? extends ResponseEntity<?>> action) {
        byte[] requestHash = sha256(json.writeValueAsBytes(requestBody));
        IdempotencyRecord existing = records.claim(call, requestHash);
        if (!existing.operation().equals(call.operation())
                || !MessageDigest.isEqual(existing.requestHash(), requestHash)) {
            throw new IdempotencyKeyReusedException();
        }
        if (existing.hasResponse()) {
            return respond(existing.responseStatus(), existing.responseLocation(), existing.responseBody());
        }

        ResponseEntity<?> response = action.get();
        int status = response.getStatusCode().value();
        URI location = response.getHeaders().getLocation();
        String locationHeader = location == null ? null : location.toString();
        String body = json.writeValueAsString(response.getBody());
        records.saveResponse(call, status, locationHeader, body);
        return respond(status, locationHeader, body);
    }

    private static ResponseEntity<String> respond(int status, String location, String body) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON);
        if (location != null) {
            response.location(URI.create(location));
        }
        return response.body(body);
    }

    private static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
