package com.limitguard.decision;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record CreditRequest(
        @NotBlank String customerRef,
        @NotNull @Positive Long amount,
        @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter currency code") String currency) {
}
