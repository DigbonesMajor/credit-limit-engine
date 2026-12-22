package com.limitguard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LimitGuardApplication {

    public static void main(String[] args) {
        SpringApplication.run(LimitGuardApplication.class, args);
    }
}
