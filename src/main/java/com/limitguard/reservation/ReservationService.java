package com.limitguard.reservation;

import java.util.Optional;
import java.util.UUID;

import com.limitguard.decision.Assessment;
import com.limitguard.decision.CreditAssessor;
import com.limitguard.decision.CreditRequest;
import com.limitguard.decision.DecisionRepository;
import com.limitguard.decision.Evaluation;
import com.limitguard.limit.CreditLimitRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    @Transactional
    ReservationResult reserve(String clientId, CreditRequest request) {
        Assessment assessment = assessor.assess(request);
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

    Reservation get(UUID id) {
        return reservations.findById(id).orElseThrow(() -> new ReservationNotFoundException(id));
    }
}
