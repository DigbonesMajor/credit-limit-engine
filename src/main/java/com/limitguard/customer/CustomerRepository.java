package com.limitguard.customer;

import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CustomerRepository {

    private final JdbcClient jdbc;

    CustomerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Customer> findByExternalRef(String externalRef) {
        return jdbc.sql("SELECT id, group_id, country_code FROM customer WHERE external_ref = :externalRef")
                .param("externalRef", externalRef)
                .query(Customer.class)
                .optional();
    }
}
