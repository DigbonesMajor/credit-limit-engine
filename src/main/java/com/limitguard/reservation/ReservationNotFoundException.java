package com.limitguard.reservation;

import java.util.UUID;

public class ReservationNotFoundException extends RuntimeException {

    ReservationNotFoundException(UUID id) {
        super("Reservation not found: " + id);
    }
}
