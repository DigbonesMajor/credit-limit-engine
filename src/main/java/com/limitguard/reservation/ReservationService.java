package com.limitguard.reservation;

import java.util.Optional;
import java.util.UUID;

import com.limitguard.decision.Assessment;
import com.limitguard.decision.CreditAssessor;
import com.limitguard.decision.CreditRequest;
import com.limitguard.decision.DecisionRepository;
import com.limitguard.decision.Evaluation;
import com.limitguard.limit.CreditLimitRepository;
import com.limitguard.persistence.LockingTransaction;
import org.springframework.stereotype.Service;

@Service
class ReservationService {

    private final CreditAssessor assessor;
    private final CreditLimitRepository limits;
    private final DecisionRepository decisions;
    private final ReservationRepository reservations;
    private final ReservationProperties properties;

    ReservationService(
            CreditAssessor assessor,
            CreditLimitRepository limits,
            DecisionRepository decisions,
            ReservationRepository reservations,
            ReservationProperties properties) {
        this.assessor = assessor;
        this.limits = limits;
        this.decisions = decisions;
        this.reservations = reservations;
        this.properties = properties;
    }

    @LockingTransaction
    ReservationResult reserve(String clientId, CreditRequest request) {
        Assessment assessment = assessor.lockAndAssess(request);
        Evaluation evaluation = assessment.evaluation();
        UUID decisionId = decisions.save(clientId, request, assessment);
        if (!evaluation.approved()) {
            return new ReservationResult(decisionId, evaluation, Optional.empty());
        }
        limits.reserve(evaluation.limitIds(), request.amount());
        UUID reservationId = reservations.hold(
                decisionId, assessment.customer().id(), request, properties.holdDuration());
        return new ReservationResult(decisionId, evaluation, Optional.of(get(reservationId)));
    }

    @LockingTransaction
    Reservation confirm(UUID id, Long requestedAmount) {
        Reservation reservation = get(id);
        long amount = requestedAmount == null ? reservation.amount() : requestedAmount;
        if (reservation.status() == ReservationStatus.CONFIRMED && reservation.confirmedAmount() == amount) {
            return reservation;
        }
        requireHeld(reservation);
        if (amount > reservation.amount()) {
            throw new ConfirmationExceedsHoldException(amount, reservation.amount());
        }
        if (!reservations.confirm(id, amount)) {
            throw new ReservationConflictException("Reservation has expired or is already closed");
        }
        limits.lockByDecision(reservation.decisionId());
        limits.settle(reservation.decisionId(), reservation.amount(), amount);
        return get(id);
    }

    @LockingTransaction
    Reservation release(UUID id) {
        Reservation reservation = get(id);
        if (reservation.status() == ReservationStatus.RELEASED) {
            return reservation;
        }
        requireHeld(reservation);
        if (!reservations.release(id)) {
            throw new ReservationConflictException("Reservation is already closed");
        }
        limits.lockByDecision(reservation.decisionId());
        limits.settle(reservation.decisionId(), reservation.amount(), 0);
        return get(id);
    }

    private static void requireHeld(Reservation reservation) {
        if (reservation.status() != ReservationStatus.HELD) {
            throw new ReservationConflictException("Reservation is already " + reservation.status());
        }
    }

    Reservation get(UUID id) {
        return reservations.findById(id).orElseThrow(() -> new ReservationNotFoundException(id));
    }
}
