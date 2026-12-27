package com.limitguard.reservation;

public class ReservationConflictException extends RuntimeException {

    ReservationConflictException(String message) {
        super(message);
    }
}
