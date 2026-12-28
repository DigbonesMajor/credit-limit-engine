package com.limitguard.idempotency;

record IdempotencyRecord(
        String operation,
        byte[] requestHash,
        Integer responseStatus,
        String responseLocation,
        String responseBody) {

    boolean hasResponse() {
        return responseStatus != null;
    }
}
