package com.limitguard.limit;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/limits/{id}")
class LimitController {

    private final LimitService service;

    LimitController(LimitService service) {
        this.service = service;
    }

    @GetMapping
    LimitDetails get(@PathVariable long id) {
        return service.get(id);
    }

    @PutMapping("/amount")
    LimitDetails changeAmount(@PathVariable long id, @Valid @RequestBody ChangeLimitRequest request) {
        return service.changeAmount(id, request.amount());
    }
}
