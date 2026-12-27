package com.limitguard.reservation;

import java.net.URI;
import java.util.UUID;

import com.limitguard.decision.CreditRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/reservations")
class ReservationController {

    private final ReservationService service;

    ReservationController(ReservationService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<ReservationResponse> reserve(
            @RequestHeader("X-Client-Id") String clientId, @Valid @RequestBody CreditRequest request) {
        if (clientId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-Client-Id must not be blank");
        }
        ReservationResult result = service.reserve(clientId, request);
        ReservationResponse response = ReservationResponse.of(request, result);
        return result.reservation()
                .map(reservation -> ResponseEntity.created(URI.create("/v1/reservations/" + reservation.id())))
                .orElseGet(ResponseEntity::ok)
                .body(response);
    }

    @PostMapping("/{id}/confirm")
    Reservation confirm(@PathVariable UUID id, @Valid @RequestBody(required = false) ConfirmRequest request) {
        return service.confirm(id, request == null ? null : request.amount());
    }

    @PostMapping("/{id}/release")
    Reservation release(@PathVariable UUID id) {
        return service.release(id);
    }

    @GetMapping("/{id}")
    Reservation get(@PathVariable UUID id) {
        return service.get(id);
    }
}
