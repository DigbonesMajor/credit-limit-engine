package com.limitguard.decision;

import java.util.List;

import com.limitguard.customer.Customer;
import com.limitguard.customer.CustomerRepository;
import com.limitguard.limit.CreditLimit;
import com.limitguard.limit.CreditLimitRepository;
import org.springframework.stereotype.Component;

@Component
public class CreditAssessor {

    private final CustomerRepository customers;
    private final CreditLimitRepository limits;

    CreditAssessor(CustomerRepository customers, CreditLimitRepository limits) {
        this.customers = customers;
        this.limits = limits;
    }

    public Assessment assess(CreditRequest request) {
        return assess(request, limits::findByOwners);
    }

    public Assessment lockAndAssess(CreditRequest request) {
        return assess(request, limits::lockByOwners);
    }

    private Assessment assess(CreditRequest request, LimitLookup lookup) {
        Customer customer = customers.findByExternalRef(request.customerRef())
                .orElseThrow(() -> InvalidCreditRequestException.unknownCustomer(request.customerRef()));
        List<CreditLimit> applicable = lookup.byOwners(customer.id(), customer.groupId(), customer.countryCode());
        if (applicable.stream().anyMatch(limit -> !limit.currency().equals(request.currency()))) {
            throw InvalidCreditRequestException.unsupportedCurrency(request.currency());
        }
        return new Assessment(
                customer,
                DecisionRule.evaluate(request.amount(), customer.requiredLimitLevels(), applicable));
    }

    @FunctionalInterface
    private interface LimitLookup {
        List<CreditLimit> byOwners(long customerId, Long groupId, String countryCode);
    }
}
