package com.limitguard.decision;

public class InvalidCreditRequestException extends RuntimeException {

    private InvalidCreditRequestException(String message) {
        super(message);
    }

    static InvalidCreditRequestException unknownCustomer(String customerRef) {
        return new InvalidCreditRequestException("Unknown customer: " + customerRef);
    }

    static InvalidCreditRequestException unsupportedCurrency(String currency) {
        return new InvalidCreditRequestException("Limits for this customer are not in " + currency);
    }
}
