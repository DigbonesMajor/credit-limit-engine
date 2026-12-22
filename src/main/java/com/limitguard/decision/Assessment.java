package com.limitguard.decision;

import com.limitguard.customer.Customer;

public record Assessment(Customer customer, Evaluation evaluation) {
}
