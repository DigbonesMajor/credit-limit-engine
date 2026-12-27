package com.limitguard.reservation;

import jakarta.validation.constraints.Positive;

record ConfirmRequest(@Positive Long amount) {
}
