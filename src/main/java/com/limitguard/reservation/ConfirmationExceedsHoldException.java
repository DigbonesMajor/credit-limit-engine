package com.limitguard.reservation;

public class ConfirmationExceedsHoldException extends RuntimeException {

    ConfirmationExceedsHoldException(long amount, long heldAmount) {
        super("Cannot confirm %d because only %d is held".formatted(amount, heldAmount));
    }
}
