package com.limitguard.decision;

import com.limitguard.limit.CreditLimit;

public record LimitCheck(CreditLimit limit, boolean passed) {
}
