package com.limitguard.limit;

public class LimitNotFoundException extends RuntimeException {

    LimitNotFoundException(long id) {
        super("Limit not found: " + id);
    }
}
