package com.limitguard.limit;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

record ChangeLimitRequest(@NotNull @PositiveOrZero Long amount) {
}
