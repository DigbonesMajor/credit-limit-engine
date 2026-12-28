package com.limitguard.reservation;

import java.net.URI;
import java.util.UUID;

import com.limitguard.decision.CreditRequest;
import com.limitguard.idempotency.IdempotentCall;
import com.limitguard.idempotency.IdempotentExecutor;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/reservations")
class ReservationController {

    private final ReservationService service;
    private final IdempotentExecutor idempotent;

    ReservationController(ReservationService service, IdempotentExecutor idempotent) {
        this.service = service;
        this.idempotent = idempotent;
    }

    @PostMapping
    ResponseEntity<String> reserve(IdempotentCall call, @Valid @RequestBody CreditRequest request) {
        return idempotent.execute(call, request, () -> toResponse(request, service.reserve(call.clientId(), request)));
    }

    @PostMapping("/{id}/confirm")
    ResponseEntity<String> confirm(
            IdempotentCall call,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ConfirmRequest request) {
        Long amount = request == null ? null : request.amount();
        return idempotent.execute(call, request, () -> ResponseEntity.ok(service.confirm(id, amount)));
    }

    @PostMapping("/{id}/release")
    ResponseEntity<String> release(IdempotentCall call, @PathVariable UUID id) {
        return idempotent.execute(call, null, () -> ResponseEntity.ok(service.release(id)));
    }

    @GetMapping("/{id}")
    Reservation get(@PathVariable UUID id) {
        return service.get(id);
    }

    private static ResponseEntity<ReservationResponse> toResponse(CreditRequest request, ReservationResult result) {
        ReservationResponse response = ReservationResponse.of(request, result);
        return result.reservation()
                .map(reservation -> ResponseEntity.created(URI.create("/v1/reservations/" + reservation.id())))
                .orElseGet(ResponseEntity::ok)
                .body(response);
    }
}
