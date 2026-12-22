package com.limitguard.customer;

import java.util.EnumSet;
import java.util.Set;

import com.limitguard.limit.LimitLevel;

public record Customer(long id, Long groupId, String countryCode) {

    public Set<LimitLevel> requiredLimitLevels() {
        return groupId == null
                ? EnumSet.of(LimitLevel.CUSTOMER, LimitLevel.COUNTRY)
                : EnumSet.allOf(LimitLevel.class);
    }
}
