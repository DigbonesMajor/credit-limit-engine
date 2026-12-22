package com.limitguard.limit;

public record CreditLimit(
        long id,
        LimitLevel level,
        String currency,
        long limitAmount,
        long reservedAmount,
        long utilisedAmount,
        long seq,
        boolean active) {

    public long exposure() {
        return reservedAmount + utilisedAmount;
    }

    public boolean canAccommodate(long amount) {
        return active && amount <= limitAmount - exposure();
    }
}
