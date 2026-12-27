package com.limitguard.limit;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
record LimitDetails(
        long id,
        LimitLevel level,
        String customerRef,
        String groupRef,
        String countryCode,
        String currency,
        long limitAmount,
        long reservedAmount,
        long utilisedAmount,
        long availableAmount,
        String status) {
}
